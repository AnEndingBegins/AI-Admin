<template>
  <ContentWrap>
    <div class="page-heading">
      <h2>{{ pageTitle }}</h2>
      <el-button @click="reload">刷新</el-button>
    </div>

    <template v-if="moduleKey === 'archive'">
      <el-form inline @submit.prevent="loadArchive">
        <el-form-item label="动物"><el-select v-model="selectedAnimalId" filterable clearable class="archive-animal-select" placeholder="选择动物耳标" @change="onArchiveAnimalChange"><el-option v-for="animal in animals" :key="animal.id" :label="animalLabel(animal)" :value="animal.id" /></el-select></el-form-item>
        <el-form-item><el-button type="primary" :loading="loading" @click="loadArchive">查询全链路档案</el-button></el-form-item>
      </el-form>
      <el-timeline v-if="archive.length">
        <el-timeline-item v-for="(event, index) in archive" :key="index" :timestamp="timelineTime(event.data)" placement="top">
          <el-card>
            <strong>{{ archiveTitle(event) }}</strong>
            <el-descriptions :column="2" border class="archive-details">
              <el-descriptions-item v-for="item in archiveFields(event)" :key="item.key" :label="item.label">
                {{ item.value }}
              </el-descriptions-item>
            </el-descriptions>
          </el-card>
        </el-timeline-item>
      </el-timeline>
      <el-empty v-else-if="searched" description="没有找到该耳标的记录" />
    </template>

    <el-tabs v-else v-model="activeSection">
      <el-tab-pane v-for="section in sections" :key="section.key" :label="section.title" :name="section.key">
        <div class="section-toolbar">
          <span>{{ section.description }}</span>
          <el-button v-if="section.fields?.length" v-hasPermi="section.createPermission ? [section.createPermission] : []" type="primary" @click="openForm(section)">新增{{ section.singular }}</el-button>
        </div>
        <el-table v-loading="loading" :data="dataBySection[section.key] || []" border row-key="id">
          <el-table-column v-for="column in section.columns" :key="column.key" :prop="column.key" :label="column.label" :min-width="column.width || 120" show-overflow-tooltip>
            <template #default="{ row }">{{ column.source ? optionLabel(column.source, row[column.key]) : formatTableCell(section, column.key, row[column.key]) }}</template>
          </el-table-column>
          <el-table-column v-if="section.actions?.length" label="操作" fixed="right" width="190">
            <template #default="{ row }">
              <el-button v-for="action in section.actions" :key="action.status || action.label" v-hasPermi="action.permission ? [action.permission] : []" link :type="action.type || 'primary'" :disabled="actionCompleted(section, row, action)" @click="runAction(section, row, action)">{{ actionCompleted(section, row, action) ? completedActionLabel(action) : action.label }}</el-button>
            </template>
          </el-table-column>
          <template #empty><el-empty description="暂无记录" /></template>
        </el-table>
      </el-tab-pane>
    </el-tabs>
  </ContentWrap>

  <el-dialog v-model="dialogVisible" :title="dialogTitle" width="600px">
    <el-form label-width="115px">
      <el-form-item v-for="field in editingSection?.fields" :key="field.key" :label="field.label" :required="field.required">
        <el-select v-if="field.options || field.source" v-model="form[field.key]" class="w-full" filterable clearable :placeholder="`请选择${field.label}`">
          <el-option v-for="option in field.options || sourceOptions(field.source!)" :key="option.value" :label="option.label" :value="option.value" :disabled="option.disabled" />
        </el-select>
        <el-date-picker v-else-if="field.type === 'date'" v-model="form[field.key]" value-format="YYYY-MM-DD" type="date" class="w-full" />
        <el-input-number v-else-if="field.type === 'number'" v-model="form[field.key]" :min="field.min ?? 0" class="w-full" />
        <el-input v-else v-model="form[field.key]" :placeholder="field.placeholder || `请输入${field.label}`" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submitForm">提交</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/config/axios'
import { getSimpleUserList } from '@/api/system/user'

interface Field { key: string; label: string; type?: string; required?: boolean; min?: number; placeholder?: string; source?: string; options?: { label: string; value: string | number }[] }
interface Section { key: string; title: string; singular: string; url: string; createUrl?: string; description: string; columns: { key: string; label: string; width?: number; source?: string }[]; createPermission?: string; fields?: Field[]; actions?: { label: string; status?: string; type?: 'primary' | 'success' | 'warning' | 'danger' | 'info'; suffix: string; permission?: string }[] }

const route = useRoute()
const moduleKey = computed(() => String(route.path.split('/').filter(Boolean).pop() || 'cages'))
const pageNames: Record<string, string> = { cages: '栏舍笼位', foster: '寄养托管', breeding: '繁育管理', health: '兽医健康', experiments: '实验分配', shipments: '销售出库', inventory: '物料库存', archive: '一猴一档' }
const pageTitle = computed(() => pageNames[moduleKey.value] || '灵长类业务')
const columns = {
  id: { key: 'id', label: '编号', width: 90 }, animal: { key: 'animal_id', label: '动物ID' }, status: { key: 'status', label: '状态' }, date: { key: 'created_at', label: '创建时间', width: 175 }
}
const moduleSections: Record<string, Section[]> = {
  cages: [
    { key: 'cages', title: '笼位列表', singular: '笼位', url: '/api/biz/primate/cages', description: '楼栋、房间、笼位与占用状态', createPermission: 'primate:cage:manage', columns: [{ key: 'building', label: '楼栋' }, { key: 'room', label: '房间' }, { key: 'cage_no', label: '笼位号' }, { key: 'occupancy_status', label: '占用状态' }, { key: 'isolation_start', label: '隔离开始' }, { key: 'isolation_end', label: '隔离结束' }, columns.date], fields: [{ key: 'building', label: '楼栋', required: true }, { key: 'room', label: '房间', required: true }, { key: 'cage_no', label: '笼位号', required: true }] },
    { key: 'moves', title: '转笼记录', singular: '转笼', url: '/api/biz/primate/cage-moves', createUrl: '/api/biz/primate/cages/{animal_id}/move', description: '记录动物转笼或转群操作', createPermission: 'primate:cage:move', columns: [columns.id, { key: 'animal_id', label: '动物', source: 'animals' }, { key: 'from_cage_id', label: '原笼位', source: 'cages' }, { key: 'to_cage_id', label: '目标笼位', source: 'cages' }, { key: 'move_time', label: '转移时间' }, { key: 'reason', label: '原因' }], fields: [{ key: 'animal_id', label: '转移动物', source: 'animals', required: true }, { key: 'cage_id', label: '目标笼位', source: 'cages', required: true }, { key: 'reason', label: '转移原因' }] }
  ],
  foster: [
    { key: 'customers', title: '客户', singular: '客户', url: '/api/biz/primate/foster/customers', createUrl: '/api/biz/primate/customers', description: '客户账号用于寄养动物本人数据范围', createPermission: 'primate:foster:manage', columns: [columns.id, { key: 'name', label: '客户名称' }, { key: 'phone', label: '联系电话' }, { key: 'user_id', label: '系统用户ID' }], fields: [{ key: 'name', label: '客户名称', required: true }, { key: 'phone', label: '联系电话' }, { key: 'user_id', label: '绑定用户ID', type: 'number' }] },
    { key: 'agreements', title: '寄养协议', singular: '协议', url: '/api/biz/primate/foster/agreements', description: '托管期限与初始费用台账', createPermission: 'primate:foster:manage', columns: [columns.id, { key: 'agreement_no', label: '协议号' }, { key: 'customer_id', label: '客户', source: 'customers' }, { key: 'start_date', label: '开始日期' }, { key: 'end_date', label: '结束日期' }, { key: 'fee', label: '费用' }, columns.status], fields: [{ key: 'customer_id', label: '客户', source: 'customers', required: true }, { key: 'agreement_no', label: '协议号', required: true }, { key: 'start_date', label: '开始日期', type: 'date', required: true }, { key: 'end_date', label: '结束日期', type: 'date', required: true }, { key: 'fee', label: '协议费用', type: 'number' }] },
    { key: 'fees', title: '费用台账', singular: '费用记录', url: '/api/biz/primate/foster/fees', description: '应收、收款与退款明细', createPermission: 'primate:foster:manage', columns: [columns.id, { key: 'agreement_id', label: '协议', source: 'agreements' }, { key: 'customer_id', label: '客户', source: 'customers' }, { key: 'entry_type', label: '类型' }, { key: 'amount', label: '金额' }, { key: 'entry_date', label: '记账日期' }, { key: 'remark', label: '备注' }], fields: [{ key: 'agreement_id', label: '寄养协议', source: 'agreements', required: true }, { key: 'entry_type', label: '类型', options: [{ label: '应收', value: 'CHARGE' }, { label: '收款', value: 'PAYMENT' }, { label: '退款', value: 'REFUND' }] }, { key: 'amount', label: '金额', type: 'number', required: true, min: 1 }, { key: 'entry_date', label: '日期', type: 'date', required: true }, { key: 'remark', label: '备注' }] }
  ],
  breeding: [{ key: 'records', title: '繁育记录', singular: '繁育事件', url: '/api/biz/primate/breeding', description: '配种、妊娠、分娩和幼仔登记；提交时保存近交检查结果', createPermission: 'primate:breed:create', columns: [columns.id, { key: 'animal_id', label: '母本', source: 'animals' }, { key: 'infant_id', label: '幼仔', source: 'animals' }, { key: 'sire_id', label: '父本', source: 'animals' }, { key: 'dam_id', label: '母本', source: 'animals' }, { key: 'event_type', label: '事件类型' }, { key: 'event_date', label: '事件日期' }, { key: 'inbreeding_result', label: '近交校验' }, { key: 'approval_status', label: '审批状态' }], fields: [{ key: 'sire_id', label: '父本动物', source: 'animals', required: true }, { key: 'dam_id', label: '母本动物', source: 'animals', required: true }, { key: 'infant_id', label: '幼仔档案', source: 'animals' }, { key: 'event_type', label: '事件类型', options: [{ label: '配种', value: 'MATING' }, { label: '妊娠', value: 'PREGNANCY' }, { label: '分娩', value: 'BIRTH' }, { label: '幼仔登记', value: 'INFANT' }] }, { key: 'event_date', label: '事件日期', type: 'date', required: true }, { key: 'remark', label: '备注' }], actions: [{ label: '通过', status: 'APPROVED', suffix: '/review', permission: 'primate:breed:review' }, { label: '驳回', status: 'REJECTED', type: 'danger', suffix: '/review', permission: 'primate:breed:review' }] }],
  health: [
    { key: 'health', title: '健康记录', singular: '健康记录', url: '/api/biz/primate/health', description: '巡栏、疫苗、诊疗及用药记录', createPermission: 'primate:health:create', columns: [columns.id, { key: 'animal_id', label: '动物', source: 'animals' }, { key: 'record_type', label: '记录类型' }, { key: 'record_time', label: '记录时间' }, { key: 'diagnosis', label: '诊疗说明' }], fields: [{ key: 'animal_id', label: '动物', source: 'animals', required: true }, { key: 'record_type', label: '记录类型', options: [{ label: '巡栏', value: 'PATROL' }, { label: '接种', value: 'VACCINE' }, { label: '诊断', value: 'DIAGNOSIS' }, { label: '治疗', value: 'TREATMENT' }] }, { key: 'diagnosis', label: '诊疗说明' }, { key: 'drug_name', label: '药品名称' }, { key: 'rest_days', label: '休药天数', type: 'number' }] },
    { key: 'vaccines', title: '疫苗计划', singular: '疫苗计划', url: '/api/biz/primate/vaccines/plans', description: '计划接种并登记实际接种', createPermission: 'primate:health:create', columns: [columns.id, { key: 'animal_id', label: '动物', source: 'animals' }, { key: 'vaccine_name', label: '疫苗名称' }, { key: 'planned_date', label: '计划日期' }, columns.status], fields: [{ key: 'animal_id', label: '动物', source: 'animals', required: true }, { key: 'vaccine_name', label: '疫苗名称', required: true }, { key: 'planned_date', label: '计划日期', type: 'date', required: true }], actions: [{ label: '登记接种', suffix: '/administer', permission: 'primate:health:create' }] }
  ],
  experiments: [{ key: 'assignments', title: '实验分配', singular: '分配记录', url: '/api/biz/primate/experiments', description: '实验分配会校验权属、动物状态和休药期', createPermission: 'primate:experiment:assign', columns: [columns.id, { key: 'animal_id', label: '动物', source: 'animals' }, { key: 'project_code', label: '项目编号' }, { key: 'assigned_at', label: '分配时间' }, { key: 'recovered_at', label: '回收时间' }, { key: 'recovery_note', label: '回收说明' }], fields: [{ key: 'animal_id', label: '动物', source: 'animals', required: true }, { key: 'project_code', label: '项目编号', required: true }], actions: [{ label: '回收', suffix: '/recover', permission: 'primate:experiment:recover' }] }],
  shipments: [{ key: 'shipments', title: '出库审批', singular: '出库申请', url: '/api/biz/primate/shipments', description: '审批时再次检查寄养权属与休药期', createPermission: 'primate:shipment:create', columns: [columns.id, { key: 'shipment_no', label: '出库单号' }, { key: 'animal_id', label: '动物', source: 'animals' }, { key: 'shipment_type', label: '类型' }, { key: 'requested_by', label: '申请人' }, { key: 'approval_status', label: '审批状态' }, { key: 'shipped_at', label: '出库时间' }], fields: [{ key: 'animal_id', label: '动物', source: 'animals', required: true }, { key: 'shipment_no', label: '出库单号', required: true }, { key: 'shipment_type', label: '出库类型', options: [{ label: '销售', value: 'SALE' }, { label: '实验转出', value: 'EXPERIMENT' }] }], actions: [{ label: '通过并出库', status: 'APPROVED', suffix: '/review', permission: 'primate:shipment:review' }, { label: '驳回', status: 'REJECTED', type: 'danger', suffix: '/review', permission: 'primate:shipment:review' }] }],
  inventory: [
    { key: 'items', title: '物料库存', singular: '物料', url: '/api/biz/primate/inventory/items', description: '药品耗材及当前余量', createPermission: 'primate:inventory:manage', columns: [columns.id, { key: 'item_code', label: '编码' }, { key: 'item_name', label: '物料名称' }, { key: 'category', label: '分类' }, { key: 'unit', label: '单位' }, { key: 'quantity', label: '余量' }], fields: [{ key: 'item_code', label: '物料编码', required: true }, { key: 'item_name', label: '物料名称', required: true }, { key: 'category', label: '分类', options: [{ label: '药品', value: 'DRUG' }, { label: '耗材', value: 'CONSUMABLE' }] }, { key: 'unit', label: '单位', required: true }] },
    { key: 'transactions', title: '库存流水', singular: '库存流水', url: '/api/biz/primate/inventory/transactions', createUrl: '/api/biz/primate/inventory/{item_id}/transactions', description: '登记药品耗材入库和领用出库', createPermission: 'primate:inventory:manage', columns: [columns.id, { key: 'item_id', label: '物料', source: 'items' }, { key: 'txn_type', label: '出入库' }, { key: 'quantity', label: '数量' }, { key: 'reference_no', label: '关联单号' }, { key: 'created_at', label: '时间' }], fields: [{ key: 'item_id', label: '物料', source: 'items', required: true }, { key: 'txn_type', label: '出入库', options: [{ label: '入库', value: 'IN' }, { label: '出库', value: 'OUT' }] }, { key: 'quantity', label: '数量', type: 'number', required: true, min: 1 }, { key: 'reference_no', label: '关联单号' }] }
  ]
}

const sections = computed(() => moduleSections[moduleKey.value] || moduleSections.cages)
const activeSection = ref('')
const dataBySection = ref<Record<string, Record<string, any>[]>>({})
type SelectOption = { label: string; value: string | number; disabled?: boolean }
const animals = ref<Record<string, any>[]>([])
const optionsBySource = reactive<Record<string, SelectOption[]>>({})
const selectedAnimalId = ref<number>()
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const editingSection = ref<Section>()
const form = reactive<Record<string, any>>({})
const earTag = ref('')
const archive = ref<Record<string, any>[]>([])
const searched = ref(false)
const userNames = ref<Record<string, string>>({})
const dialogTitle = computed(() => `新增${editingSection.value?.singular || '记录'}`)

async function loadSections() {
  if (moduleKey.value === 'archive') {
    await loadOptions(['animals'])
    return
  }
  loading.value = true
  try {
    const result = await Promise.all(sections.value.map(async (section) => [section.key, await request.get({ url: section.url })] as const))
    dataBySection.value = Object.fromEntries(result)
    await loadUserNames(result.flatMap(([, rows]) => rows))
    try {
      await loadOptions(sections.value.flatMap((section) => section.columns.map((column) => column.source).filter((source): source is string => Boolean(source))))
    } catch { /* 列表权限不足时保留原始编号，打开表单时再提示具体选项不可用 */ }
    if (!sections.value.some((section) => section.key === activeSection.value)) activeSection.value = sections.value[0]?.key || ''
  } finally {
    loading.value = false
  }
}

async function loadOptions(sources: string[]) {
  const paths: Record<string, string> = {
    animals: '/api/biz/primate/animal',
    cages: '/api/biz/primate/cages',
    customers: '/api/biz/primate/foster/customers',
    agreements: '/api/biz/primate/foster/agreements',
    items: '/api/biz/primate/inventory/items'
  }
  for (const source of [...new Set(sources)]) {
    if (!paths[source]) continue
    const rows = await request.get({ url: paths[source] }) as Record<string, any>[]
    if (source === 'animals') {
      animals.value = rows
      optionsBySource.animals = rows.map((row) => ({ label: animalLabel(row), value: row.id }))
    } else if (source === 'cages') {
      optionsBySource.cages = rows.map((row) => ({ label: cageLabel(row), value: row.id, disabled: row.occupancy_status !== 'EMPTY' }))
    } else if (source === 'customers') {
      optionsBySource.customers = rows.map((row) => ({ label: `${row.name}${row.phone ? `（${row.phone}）` : ''}`, value: row.id }))
    } else if (source === 'agreements') {
      optionsBySource.agreements = rows.map((row) => ({ label: `${row.agreement_no}（客户${row.customer_id}，${row.start_date}至${row.end_date}）`, value: row.id }))
    } else if (source === 'items') {
      optionsBySource.items = rows.map((row) => ({ label: `${row.item_name}（库存 ${row.quantity} ${row.unit || ''}）`, value: row.id }))
    }
  }
}

function sourceOptions(source: string) { return optionsBySource[source] || [] }
function animalLabel(animal: Record<string, any>) { return `${animal.earTag || animal.ear_tag || `动物${animal.id}`} · ${animal.species || '物种未填'} · ${animal.sex === 'MALE' ? '雄' : animal.sex === 'FEMALE' ? '雌' : '性别未知'}` }
function cageLabel(cage: Record<string, any>) { return `${cage.building}栋-${cage.room}室-${cage.cage_no}号（${cage.occupancy_status === 'OCCUPIED' ? '使用中' : '空闲'}）` }
function optionLabel(source: string, id: unknown) { return sourceOptions(source).find((option) => String(option.value) === String(id))?.label || (id == null ? '—' : `未找到关联记录（编号 ${id}）`) }

const personIdFields = ['requested_by', 'created_by', 'approved_by', 'operator_id', 'reviewer_id', 'user_id', 'applicant_id']
async function loadUserNames(rows: Record<string, any>[]) {
  const ids = [...new Set(rows.flatMap((row) => personIdFields.map((key) => Number(row[key])).filter((id) => Number.isInteger(id) && id > 0)))]
  if (!ids.length) { userNames.value = {}; return }
  const missingIds = ids.filter((id) => !userNames.value[String(id)])
  if (!missingIds.length) return
  try {
    const users = await getSimpleUserList() as Record<string, any>[]
    userNames.value = { ...userNames.value, ...Object.fromEntries((users || []).filter((user) => missingIds.includes(Number(user.id))).map((user) => [String(user.id), user.nickname || user.username || `用户（编号 ${user.id}）`])) }
  } catch {
    // If the user directory is temporarily unavailable, keep the ID clearly labeled instead of hiding the person field.
  }
}

const tableValueLabels: Record<string, Record<string, string>> = {
  sex: { MALE: '雄性', FEMALE: '雌性', UNKNOWN: '未知' },
  owner_type: { OWNED: '自有', FOSTER: '寄养' },
  occupancy_status: { EMPTY: '空闲', OCCUPIED: '使用中' },
  entry_type: { CHARGE: '应收', PAYMENT: '收款', REFUND: '退款' },
  event_type: { MATING: '配种', PREGNANCY: '妊娠', BIRTH: '分娩', INFANT: '幼仔登记' },
  record_type: { PATROL: '巡栏', VACCINE: '疫苗接种', DIAGNOSIS: '诊断', TREATMENT: '治疗' },
  inbreeding_result: { PASSED_TWO_GENERATION_CHECK: '通过两代血缘校验' },
  approval_status: { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' },
  shipment_type: { SALE: '销售出库', EXPERIMENT: '实验转出' },
  category: { DRUG: '药品', CONSUMABLE: '耗材' },
  txn_type: { IN: '入库', OUT: '出库' }
}
const dateFields = new Set(['birth_date', 'start_date', 'end_date', 'isolation_start', 'isolation_end', 'entry_date', 'event_date', 'record_time', 'planned_date', 'assigned_at', 'recovered_at', 'shipped_at', 'created_at', 'updated_at', 'move_time'])
function formatTableCell(section: Section, key: string, value: unknown) {
  if (value === null || value === undefined || value === '') return '—'
  const raw = String(value)
  if (personIdFields.includes(key)) return userNames.value[raw] || `用户（编号 ${raw}）`
  if (key === 'status') {
    if (section.key === 'agreements') return ({ ACTIVE: '生效', EXPIRED: '已到期', TERMINATED: '已终止' } as Record<string, string>)[raw] || raw
    if (section.key === 'vaccines') return ({ PLANNED: '待接种', DONE: '已接种', CANCELLED: '已取消' } as Record<string, string>)[raw] || raw
    return ({ ACTIVE: '在养', ASSIGNED: '实验中', SOLD: '已售出', DECEASED: '死亡', QUARANTINE: '隔离' } as Record<string, string>)[raw] || raw
  }
  const translated = tableValueLabels[key]?.[raw]
  if (translated) return translated
  if (key === 'inbreeding_result' && raw.startsWith('FAILED')) return `未通过：${raw.replaceAll('_', ' ').toLowerCase()}`
  if (dateFields.has(key)) return formatArchiveDate(value)
  return raw
}

async function openForm(section: Section) {
  editingSection.value = section
  try {
    await loadOptions((section.fields || []).map((field) => field.source).filter((source): source is string => Boolean(source)))
  } catch (error) {
    ElMessage.error('加载动物、栏舍等下拉数据失败，请确认当前账号有对应列表权限')
    return
  }
  Object.keys(form).forEach((key) => delete form[key])
  section.fields?.forEach((field) => { form[field.key] = field.type === 'number' ? undefined : (field.options?.[0]?.value ?? '') })
  dialogVisible.value = true
}

async function submitForm() {
  if (!editingSection.value) return
  const section = editingSection.value
  for (const field of section.fields || []) if (field.required && (form[field.key] === '' || form[field.key] === undefined || form[field.key] === null)) return ElMessage.warning(`请填写${field.label}`)
  saving.value = true
  try {
    const body = { ...form }
    const template = section.createUrl || section.url
    const pathKeys = Array.from(template.matchAll(/\{([a-z_]+)\}/g), (match) => match[1])
    const url = template.replace(/\{([a-z_]+)\}/g, (_match, key: string) => encodeURIComponent(String(body[key])))
    pathKeys.forEach((key) => { delete body[key] })
    await request.post({ url, data: body, silent: true })
    ElMessage.success('操作成功')
    dialogVisible.value = false
    await loadSections()
  } catch (error) {
    ElMessage.error(requestErrorMessage(error, '实验分配未完成，请检查动物状态、权属和休药期后重试'))
  } finally {
    saving.value = false
  }
}

async function runAction(section: Section, row: Record<string, any>, action: NonNullable<Section['actions']>[number]) {
  if (actionCompleted(section, row, action)) return ElMessage.info(completedActionLabel(action))
  if (action.status) await ElMessageBox.confirm(`确定执行“${action.label}”吗？`, '审批确认', { type: 'warning' })
  const body = action.status ? { status: action.status, note: '' } : { note: '管理端登记回收/接种' }
  try {
    await request.post({ url: `${section.url}/${row.id}${action.suffix}`, data: body, silent: true })
    ElMessage.success('操作成功')
    await loadSections()
  } catch (error) {
    ElMessage.error(requestErrorMessage(error, `${action.label}未完成，请刷新后重试`))
  }
}

function requestErrorMessage(error: unknown, fallback: string) {
  if (error instanceof Error && error.message && error.message !== 'error') return error.message
  if (typeof error === 'string' && error !== 'error') return error
  if (error && typeof error === 'object') {
    const value = error as Record<string, any>
    const message = value.msg || value.message || value.response?.data?.msg || value.response?.data?.message
    if (typeof message === 'string' && message.trim()) return message
  }
  return fallback
}

function actionCompleted(section: Section, row: Record<string, any>, action: NonNullable<Section['actions']>[number]) {
  if (section.key === 'assignments' && action.suffix === '/recover') return Boolean(row.recovered_at)
  if (section.key === 'vaccines' && action.suffix === '/administer') return row.status !== 'PLANNED'
  return false
}
function completedActionLabel(action: NonNullable<Section['actions']>[number]) {
  return action.suffix === '/recover' ? '已回收' : action.suffix === '/administer' ? '已接种' : action.label
}

async function loadArchive() {
  const selected = animals.value.find((animal) => animal.id === selectedAnimalId.value)
  if (selected) earTag.value = selected.earTag || selected.ear_tag || ''
  if (!earTag.value.trim()) return ElMessage.warning('请输入耳标')
  loading.value = true
  searched.value = true
  try {
    archive.value = await request.get({ url: `/api/biz/primate/archive/${encodeURIComponent(earTag.value.trim())}` })
    await loadUserNames(archive.value.map((event) => event.data || {}))
  }
  finally { loading.value = false }
}

function onArchiveAnimalChange() {
  earTag.value = animals.value.find((animal) => animal.id === selectedAnimalId.value)?.earTag || ''
  archive.value = []
  searched.value = false
}

const archiveTypeNames: Record<string, string> = {
  animal: '动物档案建档', breed: '繁育管理 · 繁育事件', offspring_breed: '繁育管理 · 幼仔血缘记录',
  health: '兽医健康 · 健康记录', vaccine_plan: '兽医健康 · 疫苗计划', drug: '兽医健康 · 用药与休药期',
  cage_move: '栏舍笼位 · 转笼记录', assignment: '实验分配 · 项目分配与回收',
  shipment: '销售出库 · 出库申请', audit: '操作审计 · 动物操作记录'
}
const archiveFieldNames: Record<string, string> = {
  id: '记录编号', ear_tag: '耳标', chip_no: '芯片号', species: '物种', sex: '性别', birth_date: '出生日期',
  source: '来源', owner_type: '权属类型', customer_id: '寄养客户编号', cage_id: '当前笼位编号', status: '动物状态',
  animal_id: '动物档案编号', infant_id: '幼仔档案编号', sire_id: '父本档案编号', dam_id: '母本档案编号',
  event_type: '繁育环节', event_date: '事件日期', inbreeding_checked: '是否完成近交校验', inbreeding_result: '近交校验结果',
  approval_status: '审批状态', remark: '备注', record_type: '健康记录类型', record_time: '记录时间', diagnosis: '诊疗说明',
  vaccine_name: '疫苗名称', planned_date: '计划接种日期', administered_at: '用药/接种时间', drug_name: '药品名称',
  rest_days: '休药天数', rest_until: '休药截止日期', building: '楼栋', room: '房间', cage_no: '笼位号',
  from_cage_id: '原笼位编号', to_cage_id: '目标笼位编号', move_time: '转笼时间', reason: '转笼原因',
  project_code: '实验项目编号', assigned_at: '分配时间', recovered_at: '回收时间', recovery_note: '回收说明',
  shipment_no: '出库单号', shipment_type: '出库类型', requested_by: '申请人编号', shipped_at: '实际出库时间',
  operator_id: '操作人编号', created_by: '创建人编号', created_at: '创建时间', updated_at: '更新时间', action: '操作内容',
  occupancy_status: '笼位状态'
}
const archiveValueNames: Record<string, Record<string, string>> = {
  sex: { MALE: '雄性', FEMALE: '雌性' }, owner_type: { OWNED: '自有', FOSTER: '寄养客户所有' },
  status: { ACTIVE: '在养', ASSIGNED: '实验中', SOLD: '已售出', DECEASED: '死亡', EMPTY: '空闲', OCCUPIED: '使用中', PLANNED: '待接种', DONE: '已完成', ACTIVE_REST: '休药期内' },
  event_type: { MATING: '配种', PREGNANCY: '妊娠', BIRTH: '分娩', INFANT: '幼仔登记' },
  record_type: { PATROL: '巡栏', VACCINE: '疫苗接种', DIAGNOSIS: '诊断', TREATMENT: '治疗' },
  inbreeding_result: { PASSED_TWO_GENERATION_CHECK: '通过两代血缘校验' },
  approval_status: { PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回' },
  shipment_type: { SALE: '销售出库', EXPERIMENT: '实验转出' },
  action: { EXPERIMENT_ASSIGN: '分配至实验项目', EXPERIMENT_RECOVER: '实验动物回收', SHIPMENT_SALE: '销售出库' }
}
function archiveTitle(event: Record<string, any>) {
  const row = event.data || {}
  if (event.type === 'breed') return `${archiveTypeNames.breed} · ${archiveValueNames.event_type?.[row.event_type] || row.event_type || '事件'}`
  if (event.type === 'health') return `${archiveTypeNames.health} · ${archiveValueNames.record_type?.[row.record_type] || row.record_type || '记录'}`
  if (event.type === 'shipment') return `${archiveTypeNames.shipment} · ${archiveValueNames.shipment_type?.[row.shipment_type] || row.shipment_type || '申请'}`
  return archiveTypeNames[event.type] || '业务流程记录'
}
function archiveFields(event: Record<string, any>) {
  const row = event.data || {}
  return Object.entries(row)
    .filter(([key, value]) => value !== null && value !== undefined && key !== 'biz_code' && key !== 'tenant_id' && key !== 'deleted')
    .map(([key, value]) => ({ key, label: archiveFieldNames[key] || key, value: formatArchiveValue(key, value, event.type) }))
}
function formatArchiveValue(key: string, value: unknown, eventType: string) {
  if (typeof value === 'boolean') return value ? '是' : '否'
  const raw = String(value)
  if (personIdFields.includes(key)) return userNames.value[raw] || `用户（编号 ${raw}）`
  if (key === 'action') {
    const actions: Record<string, string> = { CAGE_MOVE: '转笼', BREED_RECORD: '登记繁育事件', EXPERIMENT_ASSIGN: '分配至实验项目', EXPERIMENT_RECOVER: '实验动物回收', SHIPMENT_SALE: '销售出库', SHIPMENT_EXPERIMENT: '实验转出' }
    if (actions[raw]) return actions[raw]
    if (raw.startsWith('HEALTH_')) return `健康管理 · ${tableValueLabels.record_type[raw.slice(7)] || raw.slice(7)}`
  }
  if (key === 'status' && eventType === 'drug') return raw === 'ACTIVE' ? '休药期内' : raw
  if (archiveValueNames[key]?.[raw]) return archiveValueNames[key][raw]
  if (['event_date', 'record_time', 'administered_at', 'planned_date', 'rest_until', 'move_time', 'assigned_at', 'recovered_at', 'shipped_at', 'created_at', 'updated_at'].includes(key)) return formatArchiveDate(value)
  if (key.endsWith('_id') && typeof value === 'number') return `#${value}`
  return raw
}
function formatArchiveDate(value: unknown) {
  const raw = typeof value === 'number' || /^\d{10,13}$/.test(String(value)) ? Number(value) : String(value)
  const date = typeof raw === 'number' ? new Date(raw < 100000000000 ? raw * 1000 : raw) : new Date(raw)
  if (Number.isNaN(date.getTime())) return String(value)
  return new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false }).format(date)
}
function timelineTime(row: Record<string, any>) {
  const value = row.event_date || row.record_time || row.administered_at || row.move_time || row.assigned_at || row.shipped_at || row.created_at || ''
  return value ? formatArchiveDate(value) : ''
}
function reload() { return moduleKey.value === 'archive' ? loadArchive() : loadSections() }
watch(moduleKey, () => { archive.value = []; searched.value = false; void loadSections() }, { immediate: true })
</script>

<style scoped lang="scss">
.page-heading,
.section-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.page-heading h2 { margin: 0; font-size: 18px; }
.section-toolbar span { color: var(--el-text-color-secondary); }
.archive-animal-select { width: 360px; }
.archive-details { margin-top: 12px; }
</style>
