<template>
  <div class="page-container">
    <!-- 欢迎信息 -->
    <div class="welcome-info">
      <div class="welcome-header">
        <n-avatar round :size="56" :src="userStore.avatar || undefined">
          {{ userStore.nickname?.charAt(0) || 'U' }}
        </n-avatar>
        <div class="welcome-text">
          <h1 class="welcome-title">
            {{ getGreeting() }}，{{ userStore.nickname }} 👋
          </h1>
          <p class="welcome-desc">
            这是您的管理控制台，您可以在这里管理系统的各项功能
          </p>
        </div>
      </div>
      <div class="welcome-time">
        <div class="time-display">{{ currentTime }}</div>
        <div class="date-display">{{ currentDate }}</div>
      </div>
    </div>

    <!-- 质保金到期提醒 -->
    <n-card v-if="canViewWarranty" class="warranty-card" :bordered="false">
      <template #header>
        <div class="warranty-header">
          <span class="warranty-title">质保金到期提醒</span>
          <n-tag
            v-if="warrantyAlerts && (warrantyAlerts.overdueCount > 0 || warrantyAlerts.dueSoonCount > 0)"
            size="small"
            :bordered="false"
            :type="warrantyAlerts.overdueCount > 0 ? 'error' : 'warning'"
          >
            {{
              warrantyAlerts.overdueCount > 0
                ? `逾期 ${warrantyAlerts.overdueCount} 笔`
                : `临期 ${warrantyAlerts.dueSoonCount} 笔`
            }}
          </n-tag>
          <n-tag v-else-if="!warrantyLoading" size="small" :bordered="false" type="success">
            全部正常
          </n-tag>
        </div>
      </template>
      <template #header-extra>
        <n-button text type="primary" size="small" @click="goWarrantyList()">
          查看全部质保金 →
        </n-button>
      </template>

      <n-skeleton v-if="warrantyLoading" text :repeat="3" />
      <template v-else-if="warrantyAlerts">
        <div class="warranty-kpis">
          <div class="warranty-kpi is-overdue">
            <span class="wk-label">已逾期质保金</span>
            <div class="wk-main">
              <strong class="wk-count">{{ warrantyAlerts.overdueCount }} 笔</strong>
              <span class="wk-amt">¥ {{ money(warrantyAlerts.overdueAmount) }}</span>
            </div>
          </div>
          <div class="warranty-kpi is-soon">
            <span class="wk-label">即将 / 当日到期</span>
            <div class="wk-main">
              <strong class="wk-count">{{ warrantyAlerts.dueSoonCount }} 笔</strong>
              <span class="wk-amt">¥ {{ money(warrantyAlerts.dueSoonAmount) }}</span>
            </div>
          </div>
          <div class="warranty-kpi is-pending">
            <span class="wk-label">待验收 / 待补资料</span>
            <div class="wk-main">
              <strong class="wk-count">{{ warrantyAlerts.pendingCount }} 笔</strong>
              <span class="wk-amt">补齐实际验收日后自动计时</span>
            </div>
          </div>
        </div>

        <div v-if="warrantyAlerts.items.length" class="warranty-list">
          <div
            v-for="item in warrantyAlerts.items.slice(0, 5)"
            :key="item.nodeId || item.contractCode"
            class="warranty-row"
            @click="goWarrantyList(item.contractCode)"
          >
            <div class="wr-left">
              <span class="wr-code">{{ item.contractCode }}</span>
              <span class="wr-name" :title="item.contractName">{{ item.contractName || '—' }}</span>
            </div>
            <div class="wr-right">
              <span class="wr-due">到期 {{ item.dueDate || '—' }}</span>
              <strong class="wr-amount">¥ {{ money(item.remaining) }}</strong>
              <n-tag
                size="small"
                :bordered="false"
                :type="item.daysToDue <= 0 ? 'error' : 'warning'"
              >
                {{ formatWarrantyDays(item.daysToDue) }}
              </n-tag>
            </div>
          </div>
        </div>
        <div v-else class="warranty-empty">
          当前没有逾期或临期质保金节点，系统每日 09:00 自动检查并发送站内提醒。
        </div>
      </template>
    </n-card>

    <!-- 统计卡片 -->
    <div class="stat-cards">
      <n-card v-for="stat in stats" :key="stat.title" class="stat-card">
        <div class="stat-content">
          <div class="stat-icon" :style="{ background: stat.bgColor }">
            <n-icon size="24" :color="stat.color">
              <component :is="stat.icon"/>
            </n-icon>
          </div>
          <div class="stat-info">
            <n-skeleton v-if="loading" :width="60" :height="28"/>
            <div v-else class="stat-value">{{ stat.value }}</div>
            <div class="stat-title">{{ stat.title }}</div>
          </div>
        </div>
      </n-card>
    </div>

    <!-- 快捷入口 -->
    <n-card title="快捷入口">
      <div class="shortcuts-grid">
        <div
            v-for="shortcut in shortcuts"
            :key="shortcut.path"
            class="shortcut-item"
            @click="router.push(shortcut.path)"
        >
          <div class="shortcut-icon" :style="{ background: shortcut.bgColor }">
            <n-icon size="24" :color="shortcut.color">
              <component :is="shortcut.icon"/>
            </n-icon>
          </div>
          <div class="shortcut-name">{{ shortcut.name }}</div>
        </div>
      </div>
    </n-card>
  </div>
</template>

<script setup lang="ts">
import {ref, computed, onMounted, onUnmounted, markRaw} from 'vue'
import {useRouter} from 'vue-router'
import {
  PersonOutline,
  PeopleOutline,
  MenuOutline,
  ShieldCheckmarkOutline,
  SettingsOutline,
  TimerOutline,
  ServerOutline
} from '@vicons/ionicons5'
import {useUserStore} from '@/stores/user'
import {dashboardApi} from '@/api/system'
import {api as forecastApi, money, type WarrantyAlertSummary} from '@/api/forecast'

const router = useRouter()
const userStore = useUserStore()

const currentTime = ref('')
const currentDate = ref('')
const loading = ref(true)
const warrantyLoading = ref(false)
const warrantyAlerts = ref<WarrantyAlertSummary | null>(null)
const canViewWarranty = computed(
  () => userStore.hasPermission('contract:forecast:view') || userStore.hasPermission('contract:report:view')
)

function formatWarrantyDays(days: number) {
  if (days < 0) return `逾期 ${Math.abs(days)} 天`
  if (days === 0) return '当日到期'
  return `剩余 ${days} 天`
}

function goWarrantyList(code?: string) {
  router.push({
    path: '/contract/forecast',
    query: code ? { tab: 'warranties', code } : { tab: 'warranties' }
  })
}

async function loadWarrantyAlerts() {
  if (!canViewWarranty.value) return
  warrantyLoading.value = true
  try {
    warrantyAlerts.value = await forecastApi.warrantyAlerts()
  } catch (error) {
    console.error('加载质保金提醒失败', error)
  } finally {
    warrantyLoading.value = false
  }
}

// 获取问候语
function getGreeting() {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 9) return '早上好'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  if (hour < 22) return '晚上好'
  return '夜深了'
}

// 统计数据
const stats = ref([
  {
    title: '用户总数',
    value: 0,
    icon: markRaw(PersonOutline),
    color: '#111827',
    bgColor: '#F3F4F6'
  },
  {
    title: '角色数量',
    value: 0,
    icon: markRaw(PeopleOutline),
    color: '#059669',
    bgColor: '#D1FAE5'
  },
  {
    title: '菜单数量',
    value: 0,
    icon: markRaw(MenuOutline),
    color: '#2563EB',
    bgColor: '#DBEAFE'
  },
  {
    title: '权限数量',
    value: 0,
    icon: markRaw(ShieldCheckmarkOutline),
    color: '#D97706',
    bgColor: '#FEF3C7'
  }
])

// 快捷入口
const shortcuts = [
  {
    name: '用户管理',
    path: '/system/user',
    icon: markRaw(PersonOutline),
    color: '#111827',
    bgColor: '#F3F4F6'
  },
  {
    name: '角色管理',
    path: '/system/role',
    icon: markRaw(PeopleOutline),
    color: '#059669',
    bgColor: '#D1FAE5'
  },
  {
    name: '菜单管理',
    path: '/system/menu',
    icon: markRaw(MenuOutline),
    color: '#2563EB',
    bgColor: '#DBEAFE'
  },
  {
    name: '系统配置',
    path: '/system/config',
    icon: markRaw(SettingsOutline),
    color: '#7C3AED',
    bgColor: '#EDE9FE'
  },
  {
    name: '定时任务',
    path: '/monitor/job',
    icon: markRaw(TimerOutline),
    color: '#DC2626',
    bgColor: '#FEE2E2'
  },
  {
    name: '服务监控',
    path: '/monitor/server',
    icon: markRaw(ServerOutline),
    color: '#0891B2',
    bgColor: '#CFFAFE'
  }
]

// 加载统计数据
async function loadStats() {
  try {
    loading.value = true
    const data = await dashboardApi.getStats()
    stats.value[0].value = data.userCount
    stats.value[1].value = data.roleCount
    stats.value[2].value = data.menuCount
    stats.value[3].value = data.permissionCount
  } catch (error) {
    console.error('加载统计数据失败', error)
  } finally {
    loading.value = false
  }
}

// 更新时间
function updateTime() {
  const now = new Date()
  currentTime.value = now.toLocaleTimeString('zh-CN', {hour12: false})
  currentDate.value = now.toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long'
  })
}

let timer: number
onMounted(() => {
  updateTime()
  timer = window.setInterval(updateTime, 1000)
  loadStats()
  loadWarrantyAlerts()
})

onUnmounted(() => {
  clearInterval(timer)
})
</script>

<style lang="scss" scoped>
// 欢迎区域
.welcome-info {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 20px;
  padding: 24px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 1px 3px 0 rgb(0 0 0 / 0.1);
}

.warranty-card {
  margin-bottom: 20px;
  border-radius: 12px;
  box-shadow: 0 1px 3px 0 rgb(0 0 0 / 0.08);
}

.warranty-header {
  display: flex;
  align-items: center;
  gap: 8px;
}

.warranty-title {
  font-size: 15px;
  font-weight: 600;
}

.warranty-kpis {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 12px;
}

.warranty-kpi {
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--n-border-color, #ebedf0);
  background: var(--n-action-color, #f8fafc);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.warranty-kpi.is-overdue {
  border-left: 3px solid #d03050;
}

.warranty-kpi.is-soon {
  border-left: 3px solid #f0a020;
}

.warranty-kpi.is-pending {
  border-left: 3px solid #94a3b8;
}

.wk-label {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}

.wk-main {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  font-variant-numeric: tabular-nums;
}

.wk-count {
  font-size: 18px;
  font-weight: 700;
}

.wk-amt {
  font-size: 12.5px;
  color: var(--n-text-color-2, #4b5563);
}

.warranty-list {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--n-border-color, #ebedf0);
  border-radius: 8px;
  overflow: hidden;
}

.warranty-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 9px 14px;
  cursor: pointer;
  transition: background-color 0.15s ease;

  &:not(:last-child) {
    border-bottom: 1px solid var(--n-border-color, #f0f1f3);
  }

  &:hover {
    background: rgba(24, 160, 88, 0.045);
  }
}

.wr-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.wr-code {
  flex: 0 0 auto;
  padding: 1px 7px;
  border-radius: 5px;
  background: rgba(24, 160, 88, 0.1);
  color: #18a058;
  font-weight: 600;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.wr-name {
  font-size: 13px;
  color: var(--n-text-color-1, #1f2937);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wr-right {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 0 0 auto;
  font-variant-numeric: tabular-nums;
}

.wr-due {
  font-size: 12px;
  color: var(--n-text-color-3, #6b7280);
}

.wr-amount {
  font-size: 13px;
  font-weight: 600;
}

.warranty-empty {
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(24, 160, 88, 0.06);
  color: #18a058;
  font-size: 12.5px;
}

@media (max-width: 900px) {
  .warranty-kpis {
    grid-template-columns: 1fr;
  }

  .warranty-row {
    flex-direction: column;
    align-items: flex-start;
  }
}

.welcome-header {
  display: flex;
  align-items: center;
  gap: 16px;
}

.welcome-text {
  flex: 1;
}

.welcome-title {
  font-size: 22px;
  font-weight: 700;
  color: #111827;
  margin: 0 0 6px 0;
}

.welcome-desc {
  font-size: 14px;
  color: #6B7280;
  margin: 0;
}

.welcome-time {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.time-display {
  font-size: 36px;
  font-weight: 700;
  color: #111827;
  font-variant-numeric: tabular-nums;
}

.date-display {
  font-size: 14px;
  color: #6B7280;
}

.stat-cards {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;
  margin-bottom: 20px;
}

.stat-card {
  :deep(.n-card__content) {
    padding: 20px;
  }
}

.stat-content {
  display: flex;
  align-items: center;
  gap: 16px;
}

.stat-icon {
  width: 52px;
  height: 52px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.stat-value {
  font-size: 28px;
  font-weight: 700;
  color: #111827;
  line-height: 1;
}

.stat-title {
  font-size: 14px;
  color: #6B7280;
  margin-top: 4px;
}

.shortcuts-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
}

.shortcut-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 16px;
  border-radius: 12px;
  cursor: pointer;
  transition: all 0.2s;

  &:hover {
    background: #F3F4F6;
  }
}

.shortcut-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 8px;
}

.shortcut-name {
  font-size: 13px;
  color: #374151;
  font-weight: 500;
}

@media (max-width: 1200px) {
  .stat-cards {
    grid-template-columns: repeat(2, 1fr);
  }

  .shortcuts-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 768px) {
  .welcome-info,
  .welcome-header {
    flex-direction: column;
    text-align: center;
  }

  .welcome-time {
    flex-direction: column;
    align-items: center;
    gap: 4px;
  }

  .stat-cards {
    grid-template-columns: 1fr;
  }

  .shortcuts-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
