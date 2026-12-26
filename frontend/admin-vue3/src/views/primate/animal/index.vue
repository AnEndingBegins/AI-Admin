<template>
  <ContentWrap>
    <div class="toolbar">
      <div>
        <h2>灵长类动物档案</h2>
        <p>耳标、芯片、权属和当前笼位档案</p>
      </div>
      <el-button v-hasPermi="['primate:animal:create']" type="primary" @click="openCreate">新增动物</el-button>
    </div>
    <el-table v-loading="loading" :data="animals" row-key="id" border>
      <el-table-column prop="earTag" label="耳标" min-width="130" />
      <el-table-column prop="chipNo" label="芯片号" min-width="140" />
      <el-table-column prop="species" label="物种" min-width="120" />
      <el-table-column label="性别" width="90"><template #default="{ row }">{{ sexLabel(row.sex) }}</template></el-table-column>
      <el-table-column prop="birthDate" label="出生日期" width="130" />
      <el-table-column label="权属" width="100"><template #default="{ row }">{{ ownerTypeLabel(row.ownerType) }}</template></el-table-column>
      <el-table-column label="当前笼位" min-width="170">
        <template #default="{ row }">{{ cageLabel(row.cageId) }}</template>
      </el-table-column>
      <el-table-column label="寄养客户" min-width="140">
        <template #default="{ row }">{{ customerLabel(row.ownerCustomerId) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="120"><template #default="{ row }">{{ statusLabel(row.status) }}</template></el-table-column>
      <el-table-column label="操作" fixed="right" width="150">
        <template #default="{ row }">
          <el-button v-hasPermi="['primate:animal:update']" link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-hasPermi="['primate:animal:delete']" link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无动物档案" />
      </template>
    </el-table>
  </ContentWrap>

  <el-dialog v-model="dialogVisible" :title="form.id ? '编辑动物档案' : '新增动物档案'" width="640px">
    <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
      <el-row :gutter="16">
        <el-col :span="12"><el-form-item label="耳标" prop="earTag"><el-input v-model="form.earTag" /></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="芯片号"><el-input v-model="form.chipNo" /></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="物种" prop="species"><el-input v-model="form.species" /></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="性别"><el-select v-model="form.sex" class="w-full"><el-option label="未知" value="UNKNOWN" /><el-option label="雄性" value="MALE" /><el-option label="雌性" value="FEMALE" /></el-select></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="出生日期"><el-date-picker v-model="form.birthDate" type="date" value-format="YYYY-MM-DD" class="w-full" /></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="来源"><el-input v-model="form.source" /></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="权属"><el-select v-model="form.ownerType" class="w-full" @change="updateOwnerType"><el-option label="自有" value="OWNED" /><el-option label="寄养" value="FOSTER" /></el-select></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="寄养客户"><el-select v-model="form.ownerCustomerId" class="w-full" filterable clearable :disabled="form.ownerType !== 'FOSTER'" placeholder="请选择寄养客户"><el-option v-for="customer in customers" :key="customer.id" :label="`${customer.name}${customer.phone ? `（${customer.phone}）` : ''}`" :value="customer.id" /></el-select></el-form-item></el-col>
        <el-col :span="12"><el-form-item :label="form.id && form.cageId ? '当前/目标笼位' : '初始笼位'"><el-select v-model="form.cageId" class="w-full" filterable placeholder="请选择空闲栏舍笼位"><el-option v-for="cage in cages" :key="cage.id" :label="cageLabel(cage.id)" :value="cage.id" :disabled="cage.occupancy_status !== 'EMPTY' && cage.id !== form.cageId" /></el-select><div class="field-hint">首次分配笼位会直接占用空笼；已有笼位后更换会记录为转笼。</div></el-form-item></el-col>
        <el-col :span="12"><el-form-item label="状态"><el-select v-model="form.status" class="w-full"><el-option label="在养" value="ACTIVE" /><el-option label="隔离" value="QUARANTINE" /><el-option label="实验分配" value="ASSIGNED" /></el-select></el-form-item></el-col>
      </el-row>
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import request from '@/config/axios'

interface Animal {
  id?: number
  earTag: string
  chipNo?: string
  species: string
  sex: string
  birthDate?: string
  source?: string
  status: string
  ownerType: string
  ownerCustomerId?: number
  cageId?: number
  sireId?: number
  damId?: number
  assignedUserId?: number
}

const animals = ref<Animal[]>([])
const cages = ref<Record<string, any>[]>([])
const customers = ref<Record<string, any>[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const formRef = ref<FormInstance>()
const emptyForm = (): Animal => ({ earTag: '', chipNo: '', species: '', sex: 'UNKNOWN', status: 'ACTIVE', ownerType: 'OWNED' })
const form = reactive<Animal>(emptyForm())
const rules: FormRules = {
  earTag: [{ required: true, message: '请输入耳标', trigger: 'blur' }],
  species: [{ required: true, message: '请输入物种', trigger: 'blur' }]
}

async function loadAnimals() {
  loading.value = true
  try {
    animals.value = await request.get({ url: '/api/biz/primate/animal' })
    try { await loadCages() } catch { cages.value = [] }
  } finally {
    loading.value = false
  }
}

async function openCreate() {
  Object.assign(form, emptyForm())
  await loadCages()
  dialogVisible.value = true
}

async function openEdit(row: Animal) {
  Object.assign(form, emptyForm(), row)
  await loadCages()
  if (row.ownerType === 'FOSTER') await loadCustomers()
  dialogVisible.value = true
}

async function loadCages() {
  cages.value = await request.get({ url: '/api/biz/primate/cages' })
}

async function loadCustomers() {
  customers.value = await request.get({ url: '/api/biz/primate/foster/customers' })
}

function cageLabel(id?: number) {
  if (!id) return '未分配'
  const cage = cages.value.find((item) => item.id === id)
  return cage ? `${cage.building}栋-${cage.room}室-${cage.cage_no}号` : `笼位 ${id}`
}

function customerLabel(id?: number) {
  if (!id) return '—'
  const customer = customers.value.find((item) => item.id === id)
  return customer ? customer.name : `客户 ${id}`
}

function sexLabel(value?: string) { return ({ MALE: '雄性', FEMALE: '雌性', UNKNOWN: '未知' } as Record<string, string>)[value || ''] || value || '未知' }
function ownerTypeLabel(value?: string) { return ({ OWNED: '自有', FOSTER: '寄养' } as Record<string, string>)[value || ''] || value || '—' }
function statusLabel(value?: string) { return ({ ACTIVE: '在养', QUARANTINE: '隔离', ASSIGNED: '实验中', SOLD: '已售出', DECEASED: '死亡' } as Record<string, string>)[value || ''] || value || '—' }

async function updateOwnerType(value: string) {
  if (value === 'FOSTER') await loadCustomers()
  else form.ownerCustomerId = undefined
}

async function save() {
  await formRef.value?.validate()
  saving.value = true
  try {
    if (form.id) await request.put({ url: `/api/biz/primate/animal/${form.id}`, data: form })
    else await request.post({ url: '/api/biz/primate/animal', data: form })
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await loadAnimals()
  } finally {
    saving.value = false
  }
}

async function remove(row: Animal) {
  await ElMessageBox.confirm(`确定删除耳标为 ${row.earTag} 的动物档案吗？`, '提示', { type: 'warning' })
  await request.delete({ url: `/api/biz/primate/animal/${row.id}` })
  ElMessage.success('删除成功')
  await loadAnimals()
}

loadAnimals()
</script>

<style scoped lang="scss">
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
}

h2 {
  margin: 0;
  font-size: 18px;
}

p {
  margin: 6px 0 0;
  color: var(--el-text-color-secondary);
}

.field-hint {
  width: 100%;
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
</style>
