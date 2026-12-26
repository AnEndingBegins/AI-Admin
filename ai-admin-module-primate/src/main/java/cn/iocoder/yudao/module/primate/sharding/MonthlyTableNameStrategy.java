package cn.iocoder.yudao.module.primate.sharding;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Monthly physical table naming helper. Call within(date, work) around a dated write/query. */
public final class MonthlyTableNameStrategy {
    private static final ThreadLocal<LocalDate> EVENT_DATE = new ThreadLocal<>();
    private static final DateTimeFormatter SUFFIX = DateTimeFormatter.ofPattern("yyyyMM");
    private MonthlyTableNameStrategy() { }
    public static String resolve(String logicalTable) {
        LocalDate date = EVENT_DATE.get();
        return logicalTable + "_" + (date == null ? LocalDate.now() : date).format(SUFFIX);
    }
    public static <T> T within(LocalDate eventDate, Work<T> work) {
        EVENT_DATE.set(eventDate == null ? LocalDate.now() : eventDate);
        try { return work.run(); } finally { EVENT_DATE.remove(); }
    }
    public interface Work<T> { T run(); }
}
