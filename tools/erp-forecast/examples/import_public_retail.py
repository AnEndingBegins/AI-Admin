"""Build an isolated 365-day ERP cohort from public retail data and labelled scenarios."""
import argparse
import csv
import json
from collections import Counter, defaultdict
from dataclasses import dataclass
from datetime import date, datetime, timedelta
from decimal import Decimal
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from python_calamine import CalamineWorkbook
from make_erp_mysql_demo import insert_statements

BASE = 9430000
LINE_BASE = 9460000
DAY = timedelta(days=1)
DAYS = 365
WAREHOUSES = {
    "uci": (BASE + 1, "英国零售观测仓（UCI）"),
    "domestic": (BASE + 2, "华东季节商品仓（情景）"),
    "export": (BASE + 3, "跨境礼品活动仓（情景）"),
    "cumcm": (BASE + 4, "中国生鲜观测仓（公开样本）"),
}
EVENTS = {
    "端午节": date(2026, 6, 19), "中秋节": date(2026, 9, 25),
    "双十一": date(2026, 11, 11), "黑色星期五": date(2026, 11, 27),
    "双十二": date(2026, 12, 12), "圣诞节": date(2026, 12, 25),
}
DOMESTIC = (
    ("亚麻短袖衬衫", "summer", 139), ("轻薄防晒衬衫", "summer", 119),
    ("宽松棉质短袖衬衫", "summer", 109), ("海盐蓝休闲短袖衬衫", "summer", 129),
    ("中长款保暖棉服", "winter", 329), ("连帽绗缝棉服", "winter", 269),
    ("儿童防风棉服", "winter", 219), ("轻量立领棉服", "winter", 259),
    ("广式莲蓉月饼 6枚礼盒", "midautumn", 89), ("苏式桃仁月饼 8枚礼盒", "midautumn", 76),
    ("低糖豆沙月饼 4枚装", "midautumn", 65), ("广式蛋黄月饼 4枚装", "midautumn", 79),
    ("咸蛋黄鲜肉粽 6只装", "dragon", 59), ("豆沙糯米粽 8只装", "dragon", 52),
    ("五谷杂粮粽 6只装", "dragon", 49), ("端午什锦粽礼盒 8只装", "dragon", 78),
)
CATEGORY = {"uci": 0, "export": 1, "summer": 2, "winter": 2, "midautumn": 3, "dragon": 3, "cumcm": 4}


@dataclass(frozen=True)
class Product:
    id: int
    name: str
    sku: str
    cohort: str
    profile: str
    source_code: str
    price: Decimal
    original: tuple[int, ...]


def workbook_from_zip(path):
    with ZipFile(path) as archive:
        member = next(name for name in archive.namelist() if name.lower().endswith(".xlsx"))
        return CalamineWorkbook.from_filelike(BytesIO(archive.read(member)))


def uci_products(path, target_last):
    book = workbook_from_zip(path)
    sheet = book.get_sheet_by_index(0)
    reference = date(2011, 12, 6)
    last = reference - DAY * ((reference.weekday() - target_last.weekday()) % 7)
    first = last - DAY * (DAYS - 1)
    names, prices, series = defaultdict(Counter), defaultdict(Counter), defaultdict(Counter)
    for invoice, code, label, count, stamp, price, _, country, *_ in sheet.iter_rows():
        if country != "United Kingdom" or not hasattr(stamp, "date"):
            continue
        day = stamp.date()
        sku = str(code)
        if not (first <= day <= last) or str(invoice).upper().startswith("C"):
            continue
        if not sku[:1].isdigit() or not label or count <= 0 or price <= 0:
            continue
        series[sku][day] += int(count)
        names[sku][str(label).strip()] += 1
        prices[sku][float(price)] += 1
    eligible = sorted(series, key=lambda sku: (-len(series[sku]), sku))
    if len(eligible) < 64:
        raise ValueError("Public source lacks enough SKU histories")
    products = []
    for index, code in enumerate(eligible[:64]):
        label = names[code].most_common(1)[0][0].title()[:95]
        original = tuple(series[code][first + DAY * i] for i in range(DAYS))
        # Use a fixed illustrative CNY repricing for ERP, not a historical FX claim.
        cost = Decimal(str(prices[code].most_common(1)[0][0])) * 9
        if index < 52:
            cohort, profile, name, sku, price = "uci", "uci", label, f"UCI-{code}", cost
        else:
            cohort, profile, name, sku, price = "export", "export", label, f"UCI-EVENT-{code}", cost
        products.append(Product(BASE + 100 + index, name, sku, cohort, profile, code, price, original))
    for index, (label, profile, price) in enumerate(DOMESTIC):
        source = products[index + 12]
        products.append(Product(BASE + 200 + index, label, f"CN-SEASON-{index+1:02}", "domestic", profile,
                                source.source_code, Decimal(price), source.original))
    return products, first


def cumcm_products(directory, target_last):
    if not directory:
        return [], None
    book = CalamineWorkbook.from_path(str(directory / "附件1.xlsx"))
    metadata = {str(code): str(name) for code, name, *_ in list(book.get_sheet_by_index(0).iter_rows())[1:]}
    last = date(2023, 6, 30)
    last -= DAY * ((last.weekday() - target_last.weekday()) % 7)
    first = last - DAY * (DAYS - 1)
    sales = defaultdict(Counter)
    for stamp, _, code, kg, price, sale_type, *_ in CalamineWorkbook.from_path(
        str(directory / "附件2.xlsx")
    ).get_sheet_by_index(0).iter_rows():
        if sale_type != "销售" or str(code) not in metadata:
            continue
        day = stamp.date() if hasattr(stamp, "date") else stamp if isinstance(stamp, date) else date.fromisoformat(str(stamp))
        if first <= day <= last and kg > 0 and price > 0:
            sales[str(code)][day] += round(kg * 1000)  # ERP uses integer grams.
    selected = sorted((sku for sku in sales if sku in metadata), key=lambda sku: (-len(sales[sku]), sku))[:12]
    if not selected:
        raise ValueError("No usable sales in Chinese competition dataset")
    products = [Product(BASE + 300 + i, metadata[sku] + "（生鲜）", f"CN-CUMCM-{sku}",
                        "cumcm", "cumcm", sku, Decimal("0.008"),
                        tuple(sales[sku][first + DAY * j] for j in range(DAYS)))
                for i, sku in enumerate(selected)]
    return products, first


def scenario(product, day, qty, typical):
    profile = product.profile
    if profile in ("uci", "cumcm"):
        return qty, "", 0, 0
    order = ("双十一", "双十二") if product.cohort == "domestic" else ("黑色星期五", "圣诞节")
    base_factor = {"summer": 2.0 if 5 <= day.month <= 8 else .48,
                   "winter": 2.0 if day.month >= 11 or day.month <= 2 else .45,
                   "midautumn": .10, "dragon": .10, "export": 1.0}[profile]
    festival = {"midautumn": "中秋节", "dragon": "端午节"}.get(profile)
    if festival and 0 <= (EVENTS[festival] - day).days <= 13:
        countdown = (EVENTS[festival] - day).days
        factor = 1.4 + (13 - countdown) * .15
        return round(max(qty * .65, typical * .55) * factor), festival, 1, int(countdown <= 2)
    for event in order:
        if 0 <= (EVENTS[event] - day).days <= (10 if event == "圣诞节" else 3):
            countdown = (EVENTS[event] - day).days
            gain = 2.5 if countdown <= 1 and event != "圣诞节" else 1.6
            if event == "圣诞节":
                gain = 1.85 if 2 <= countdown <= 6 else (1.3 if countdown else .65)
            if profile not in ("midautumn", "dragon"):
                return round(max(qty, typical * .45) * base_factor * gain), event, 1, int(event == "圣诞节")
    label = "夏装旺季" if profile == "summer" and base_factor > 1 else ""
    if profile == "winter" and base_factor > 1:
        label = "冬装旺季"
    return round(qty * base_factor), label, 0, 0


def build_rows(products, target_first, uci_first, cn_first):
    data, observations = defaultdict(list), []
    data["erp_product_unit"] += [dict(id=BASE+1, name="销售件", status=0),
                                 dict(id=BASE+2, name="克（生鲜）", status=0)]
    for index, label in enumerate(("英国公开礼品", "跨境促销礼品", "应季服饰", "节令食品", "中国公开生鲜")):
        data["erp_product_category"].append(dict(id=BASE+1+index, parent_id=0, name=label, status=0, sort=30+index))
    for cohort, (warehouse, name) in WAREHOUSES.items():
        group = [product for product in products if product.cohort == cohort]
        if not group:
            continue
        source = "公开零售销量按日汇总后平移" if cohort in ("uci", "cumcm") else "公开销量波动加节日与季节假设"
        data["erp_warehouse"].append(dict(id=warehouse, name=name, status=0, default_status=0,
                                          sort=30+warehouse-BASE, remark=source))
        data["erp_customer"].append(dict(id=warehouse, name=name.replace("仓", "渠道"), status=0, sort=0, remark=source))
        data["erp_supplier"].append(dict(id=warehouse, name=name.replace("仓", "供货汇总"), status=0, sort=0, remark=source))
        unit = BASE+2 if cohort == "cumcm" else BASE+1
        origin = cn_first if cohort == "cumcm" else uci_first
        demand = {}
        stock = {}
        for product in group:
            data["erp_product"].append(dict(id=product.id, name=product.name, bar_code=product.sku,
                                            category_id=BASE+1+CATEGORY[product.profile], unit_id=unit, status=0,
                                            purchase_price=product.price*Decimal(".65"), sale_price=product.price,
                                            min_price=product.price*Decimal(".8"), remark=source))
            typical = sum(product.original) / DAYS
            demand[product.id] = []
            for i, qty in enumerate(product.original):
                day = target_first + DAY*i
                result, event, promo, holiday = scenario(product, day, qty, typical)
                demand[product.id].append(result)
                observations.append((product.id, product.sku, product.name, warehouse, name, day, origin+DAY*i, qty,
                                     result, event, promo, holiday, cohort, product.source_code))
            # Use recent dispatch volume to choose the final buffer for sample inventory.
            stock[product.id] = max(1, round(sum(demand[product.id][-28:]) / 4))
        balances = Counter()
        for i in range(DAYS):
            day = target_first + DAY*i
            if i % 28 == 0:
                batch = i//28
                inbound_id = BASE+1500+100*(warehouse-BASE)+batch
                inbound_no = f"RK-OPEN-{warehouse-BASE}-{day:%Y%m%d}"
                received = f"{day} 07:30:00"
                amounts = {
                    product.id: max(0, sum(demand[product.id][i:i+28]) + stock[product.id] - balances[product.id])
                    for product in group
                }
                data["erp_stock_in"].append(dict(id=inbound_id, no=inbound_no, supplier_id=warehouse, in_time=received,
                    total_count=sum(amounts.values()), total_price=sum(amounts[p.id]*p.price*Decimal(".65") for p in group),
                    status=20, remark=source))
                for product in group:
                    qty = amounts[product.id]
                    if qty <= 0:
                        continue
                    balances[product.id] += qty
                    line = LINE_BASE+50000+len(data["erp_stock_in_item"])
                    cost = product.price*Decimal(".65")
                    data["erp_stock_in_item"].append(dict(id=line,in_id=inbound_id,warehouse_id=warehouse,
                        product_id=product.id,product_unit_id=unit,product_price=cost,count=qty,total_price=qty*cost,remark="周期补货"))
                    data["erp_stock_record"].append(dict(id=line,product_id=product.id,warehouse_id=warehouse,
                        count=qty,total_count=balances[product.id],biz_type=10,biz_id=inbound_id,
                        biz_item_id=line,biz_no=inbound_no,create_time=received))
            active = [(product,demand[product.id][i]) for product in group if demand[product.id][i]]
            if not active:
                continue
            document = BASE + 500*(warehouse-BASE) + i
            order_no = f"XS-OPEN-{warehouse-BASE}-{day:%Y%m%d}"
            ship_no = f"CK-OPEN-{warehouse-BASE}-{day:%Y%m%d}"
            event_names = sorted({scenario(p, day, p.original[i], 0)[1] for p,_ in active} - {""})
            note = source + (" · " + "、".join(event_names) if event_names else "")
            count=sum(qty for _,qty in active)
            total=sum(p.price*qty for p,qty in active)
            shipped=f"{day} 16:00:00"
            data["erp_sale_order"].append(dict(id=document,no=order_no,status=20,customer_id=warehouse,
                order_time=f"{day} 09:00:00",total_count=count,total_price=total,total_product_price=total,
                total_tax_price=0,discount_percent=0,discount_price=0,deposit_price=0,out_count=count,return_count=0,remark=note))
            data["erp_sale_out"].append(dict(id=document,no=ship_no,status=20,customer_id=warehouse,out_time=shipped,
                order_id=document,order_no=order_no,total_count=count,total_price=total,receipt_price=0,
                total_product_price=total,total_tax_price=0,discount_percent=0,discount_price=0,other_price=0,remark=note))
            for product,qty in active:
                line=LINE_BASE+len(data["erp_sale_out_items"])
                sale=dict(id=line,product_id=product.id,product_unit_id=unit,product_price=product.price,
                          count=qty,total_price=product.price*qty,tax_percent=0,tax_price=0,remark="")
                data["erp_sale_order_items"].append(sale|dict(order_id=document,out_count=qty,return_count=0))
                data["erp_sale_out_items"].append(sale|dict(out_id=document,order_item_id=line,warehouse_id=warehouse))
                balances[product.id] -= qty
                assert balances[product.id] >= 0
                data["erp_stock_record"].append(dict(id=line,product_id=product.id,warehouse_id=warehouse,
                    count=-qty,total_count=balances[product.id],biz_type=50,biz_id=document,biz_item_id=line,
                    biz_no=ship_no,create_time=shipped))
        for product in group:
            assert balances[product.id] == stock[product.id]
            data["erp_stock"].append(dict(id=product.id,product_id=product.id,warehouse_id=warehouse,count=stock[product.id]))
    return data, observations


def write_day_context(path, observations, stock_records):
    movements = defaultdict(list)
    for row in stock_records:
        stamp = datetime.fromisoformat(row["create_time"])
        key = row["warehouse_id"], row["product_id"], stamp.date()
        movements[key].append((stamp.hour * 60 + stamp.minute, row["total_count"]))
    balances = Counter()
    with path.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream)
        writer.writerow(("warehouse_id", "product_id", "date", "available_minutes",
                         "discount_rate", "promo_phase", "known_at"))
        for product, sku, label, warehouse, name, day, origin, source_qty, qty, event, promo, holiday, cohort, code in observations:
            key = warehouse, product
            available, previous = 0, 0
            # The isolated fixture starts with a known zero opening balance.
            for minute, balance in sorted(movements[warehouse, product, day]):
                if balances[key] > 0:
                    available += minute - previous
                balances[key], previous = balance, minute
            if balances[key] > 0:
                available += 1440 - previous
            discount, phase, known = None, None, None
            if promo:
                deadline = EVENTS[event]
                days_before = (deadline - day).days
                phase = "peak" if days_before <= 1 else "preview"
                # Illustrative published plans, independent of the day's realised quantity.
                discount = "0.20" if phase == "peak" else "0.10"
                known = deadline - DAY * 21
            writer.writerow((warehouse, product, day, available, discount, phase, known))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("uci_zip",type=Path)
    parser.add_argument("output",type=Path)
    parser.add_argument("--cumcm",type=Path)
    parser.add_argument("--as-of",type=date.fromisoformat,required=True)
    args=parser.parse_args()
    products, source_first=uci_products(args.uci_zip,args.as_of)
    chinese, cn_first=cumcm_products(args.cumcm,args.as_of)
    products.extend(chinese)
    target_first=args.as_of-DAY*(DAYS-1)
    data, observations=build_rows(products,target_first,source_first,cn_first)
    tables=("erp_product_unit","erp_product_category","erp_customer","erp_supplier","erp_warehouse",
            "erp_product","erp_stock","erp_stock_in","erp_stock_in_item","erp_sale_order",
            "erp_sale_order_items","erp_sale_out","erp_sale_out_items","erp_stock_record")
    args.output.mkdir(parents=True,exist_ok=True)
    with (args.output/"import-erp.sql").open("w",encoding="utf-8",newline="\n") as output:
        output.write("-- UCI Online Retail (Chen, 2015), DOI 10.24432/C5BW33, CC BY 4.0. See report for changes.\n")
        output.write("START TRANSACTION;\n")
        for table in tables:
            if data[table]:
                for statement in insert_statements(table,data[table],1,1):
                    output.write(statement.replace("'ERP-FORECAST-DEMO'", "'1'"))
        output.write("COMMIT;\n")
    with (args.output/"daily-sales.csv").open("w",encoding="utf-8-sig",newline="") as output:
        writer=csv.writer(output)
        writer.writerow(("product_id","sku","product","warehouse_id","warehouse","date","source_date",
                         "source_qty","sale_qty","event","promo_flag","holiday_flag","cohort","source_sku"))
        writer.writerows(observations)
    write_day_context(args.output / "day-context.csv", observations, data["erp_stock_record"])
    metadata={"first_date":str(target_first),"as_of":str(args.as_of),"uci_first":str(source_first),
              "cumcm_first":str(cn_first) if cn_first else None,"counts":{k:len(v) for k,v in data.items()},
              "cohorts":dict(Counter(p.cohort for p in products)),"series_rows":len(observations)}
    (args.output/"manifest.json").write_text(json.dumps(metadata,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(metadata,ensure_ascii=False))


if __name__ == "__main__":
    main()
