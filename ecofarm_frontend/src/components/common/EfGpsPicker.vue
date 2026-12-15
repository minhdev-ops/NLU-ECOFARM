<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { divIcon, map, marker, tileLayer } from 'leaflet'
import type { Map as LMap, Marker } from 'leaflet'
import 'leaflet/dist/leaflet.css'

const props = defineProps<{
  modelValue: { lat: number | null; lng: number | null }
}>()

const emit = defineEmits<{ (e: 'update:modelValue', value: { lat: number; lng: number }): void }>()

const DEFAULT = { lat: 10.8712, lng: 106.7915 }

const el = ref<HTMLElement | null>(null)
const selected = ref<{ lat: number; lng: number } | null>(null)
let mapRef: LMap | null = null
let markerRef: Marker | null = null
let observer: ResizeObserver | null = null

const hasCoords = () => props.modelValue.lat != null && props.modelValue.lng != null

const place = (lat: number, lng: number) => {
  selected.value = { lat, lng }
  markerRef?.setLatLng([lat, lng])
  emit('update:modelValue', { lat, lng })
}

const syncMarker = () => {
  if (!hasCoords()) return
  const lat = props.modelValue.lat as number
  const lng = props.modelValue.lng as number
  if (selected.value?.lat === lat && selected.value.lng === lng) return
  selected.value = { lat, lng }
  markerRef?.setLatLng([lat, lng])
}

onMounted(() => {
  const node = el.value
  if (!node) return
  const start = hasCoords()
    ? { lat: props.modelValue.lat as number, lng: props.modelValue.lng as number }
    : DEFAULT
  if (hasCoords()) selected.value = start

  mapRef = map(node).setView([start.lat, start.lng], 15)
  tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
    maxZoom: 19,
  }).addTo(mapRef)
  markerRef = marker([start.lat, start.lng], {
    draggable: true,
    icon: divIcon({ className: 'ef-gps__pin', iconSize: [18, 18] }),
  }).addTo(mapRef)
  markerRef.on('dragend', () => {
    const pos = markerRef?.getLatLng()
    if (pos) place(pos.lat, pos.lng)
  })
  mapRef.on('click', (e) => place(e.latlng.lat, e.latlng.lng))

  observer = new ResizeObserver(() => mapRef?.invalidateSize())
  observer.observe(node)
  nextTick(() => mapRef?.invalidateSize())
})

watch(() => props.modelValue, syncMarker)

onUnmounted(() => {
  observer?.disconnect()
  observer = null
  mapRef?.remove()
  mapRef = null
  markerRef = null
})
</script>

<template>
  <div class="ef-gps">
    <div ref="el" class="ef-gps__map" />
    <p class="ef-gps__coords">
      {{ selected ? `${selected.lat.toFixed(6)}, ${selected.lng.toFixed(6)}` : 'Chưa chọn toạ độ' }}
    </p>
  </div>
</template>

<style scoped>
.ef-gps__map {
  height: 400px;
  border-radius: var(--radius-md);
}

.ef-gps__coords {
  margin: 8px 0 0;
  font-size: var(--fs-sm);
  color: var(--ink-500);
  font-variant-numeric: tabular-nums;
}

:deep(.ef-gps__pin) {
  border: 2px solid #fff;
  border-radius: 50%;
  background: var(--brand-600);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.4);
}
</style>
