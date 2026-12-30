<script setup>
import { availability } from "../catalog.js";
const slots = defineModel({ type: Array, required: true });
</script>

<template>
  <div class="availability-grid">
    <fieldset v-for="group in availability" :key="group.day">
      <legend>{{ group.day }}</legend>
      <label v-for="slot in group.slots" :key="slot.code">
        <input v-model="slots" type="checkbox" :value="slot.code" :aria-label="group.day + slot.label" />
        <span>{{ slot.label }}</span>
      </label>
    </fieldset>
  </div>
</template>
