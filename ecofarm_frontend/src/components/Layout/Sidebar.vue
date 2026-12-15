<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { useUserStore } from '@/stores'

interface NavItem {
  name: string
  label: string
  icon: string
  roles?: string[]
  section: 'main' | 'catalog' | 'quality'
}

const props = defineProps<{
  mobileOpen?: boolean
}>()

const emit = defineEmits<{
  close: []
}>()

const route = useRoute()
const userStore = useUserStore()

const userRoles = computed(() => userStore.user?.role ?? [])

const NAV_ITEMS: NavItem[] = [
  { name: 'dashboard', label: 'Tổng quan', icon: 'sliders', roles: ['ADMIN', 'ENGINEER'], section: 'main' },
  { name: 'batches', label: 'Quản lý lô dưa', icon: 'seedling', roles: ['ENGINEER', 'ADMIN', 'FARMER'], section: 'main' },
  { name: 'greenhouses', label: 'Nhà màng', icon: 'warehouse', roles: ['ADMIN', 'ENGINEER', 'FARMER'], section: 'catalog' },
  { name: 'varieties', label: 'Giống dưa', icon: 'leaf', roles: ['ADMIN', 'ENGINEER', 'FARMER'], section: 'catalog' },
  { name: 'certificates', label: 'Chứng nhận VietGAP', icon: 'shield-halved', roles: ['ADMIN', 'ENGINEER', 'FARMER'], section: 'catalog' },
  { name: 'batch-activation', label: 'Kích hoạt lô & In tem', icon: 'box-open', roles: ['PACKER', 'ENGINEER', 'ADMIN'], section: 'quality' },
  { name: 'exported-batches', label: 'Lô đã xuất', icon: 'file-export', roles: ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'], section: 'quality' },
  { name: 'shipments', label: 'Phiếu xuất kho', icon: 'truck', roles: ['ADMIN', 'ENGINEER', 'PACKER', 'QUALITY_CONTROL'], section: 'quality' },
  { name: 'event-review', label: 'Duyệt nhật ký', icon: 'list-check', roles: ['ENGINEER', 'ADMIN'], section: 'quality' },
  { name: 'qc-harvest', label: 'Kiểm định & Thu hoạch', icon: 'clipboard-check', roles: ['ENGINEER', 'ADMIN', 'QUALITY_CONTROL'], section: 'quality' },
]

const canAccess = (roles?: string[]) =>
  !roles?.length || userRoles.value.some((r) => roles.includes(r))

const visibleItems = computed(() => NAV_ITEMS.filter((item) => canAccess(item.roles)))

const sections = computed(() => [
  { key: 'main', title: 'Vụ mùa', items: visibleItems.value.filter((i) => i.section === 'main') },
  { key: 'catalog', title: 'Danh mục', items: visibleItems.value.filter((i) => i.section === 'catalog') },
  { key: 'quality', title: 'Chất lượng & truy xuất', items: visibleItems.value.filter((i) => i.section === 'quality') },
].filter((s) => s.items.length > 0))

const isActive = (name: string) => {
  if (route.name === name) return true
  if (name === 'batches' && (route.name === 'batch-detail' || route.name === 'batch-log')) return true
  if (name === 'batch-activation' && route.name === 'batch-activation-detail') return true
  if (name === 'qc-harvest' && route.name === 'batch-qc') return true
  return false
}
</script>

<template>
  <div>
    <div
      v-if="props.mobileOpen"
      class="ef-sidebar-backdrop d-lg-none position-fixed top-0 start-0 w-100 h-100"
      aria-hidden="true"
      @click="emit('close')"
    />

    <aside
      class="ef-sidebar"
      :class="{ 'is-open': props.mobileOpen }"
      aria-label="Điều hướng chính"
    >
      <div class="ef-sidebar-header">
        <RouterLink :to="{ name: 'dashboard' }" class="ef-brand" @click="emit('close')">
          <span class="ef-brand-icon">
            <FontAwesomeIcon icon="leaf" aria-hidden="true" />
          </span>
          <span class="lh-1">
            EcoFarm
            <span class="ef-brand-sub">Melon Trace</span>
          </span>
        </RouterLink>

        <BButton
          size="sm"
          variant="outline-secondary"
          class="d-lg-none"
          aria-label="Đóng menu"
          @click="emit('close')"
        >
          <FontAwesomeIcon icon="xmark" aria-hidden="true" />
        </BButton>
      </div>

      <nav class="ef-nav" aria-label="Chức năng">
        <div v-for="section in sections" :key="section.key">
          <p class="ef-nav-title">{{ section.title }}</p>
          <ul class="ef-nav-list">
            <li v-for="item in section.items" :key="item.name">
              <RouterLink
                :to="{ name: item.name }"
                class="nav-link ef-nav-link"
                :class="{ active: isActive(item.name) }"
                :aria-current="isActive(item.name) ? 'page' : undefined"
                @click="emit('close')"
              >
                <FontAwesomeIcon :icon="item.icon" fixed-width aria-hidden="true" />
                <span>{{ item.label }}</span>
              </RouterLink>
            </li>
          </ul>
        </div>
      </nav>

      <div class="ef-sidebar-foot">
        <RouterLink
          :to="{ name: 'customer-trace' }"
          class="btn btn-outline-primary btn-sm"
          @click="emit('close')"
        >
          <FontAwesomeIcon icon="magnifying-glass" aria-hidden="true" />
          <span>Tra cứu công khai</span>
        </RouterLink>
      </div>
    </aside>
  </div>
</template>
