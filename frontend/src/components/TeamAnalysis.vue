<script setup>
import { computed, ref, watch } from "vue";
import { api } from "../api.js";
import { slotLabel } from "../catalog.js";

const props = defineProps({
  teamId: { type: String, default: "" },
  experiment: { type: Object, default: null },
  refreshKey: { type: Number, default: 0 }
});
const endpoint = computed(() => {
  if (props.experiment) return "/ai/experiment";
  return props.teamId ? "/teams/" + props.teamId + "/analysis" : "/ai/demo";
});
const capabilities = ref(null);
const mode = ref("local");
const report = ref(null);
const busy = ref(false);
const error = ref("");
const names = { local: "本地模型", deepseek: "DeepSeek", rules: "规则分析" };
const heading = computed(() => props.experiment ? "AI 解读实验" : props.teamId ? "AI 备赛分析" : "AI 分析示例");
const disabled = computed(() => busy.value || !capabilities.value);
const resultLabel = computed(() => {
  const { source, model } = report.value;
  return source === "rules" || !model ? names[source] : names[source] + " · " + model;
});
const timeLabels = computed(() => report.value.metrics?.commonSlots.map(slotLabel).join("、"));
let revision = 0;

watch(endpoint, async (_, old, onCleanup) => {
  let active = true;
  onCleanup(() => { active = false; });
  capabilities.value = null;
  mode.value = "local";
  error.value = "";
  try {
    const available = await api(props.teamId ? endpoint.value : "/ai/options");
    if (!active) return;
    capabilities.value = available;
    mode.value = available.deepseek ? "deepseek" : available.local ? "local" : "rules";
  } catch (problem) {
    if (active) error.value = problem.message;
  }
}, { immediate: true });

watch([endpoint, () => props.experiment, () => props.refreshKey, mode], () => {
  revision++;
  busy.value = false;
  report.value = null;
  error.value = "";
});

async function analyze() {
  if (disabled.value) return;
  const version = ++revision;
  busy.value = true;
  error.value = "";
  report.value = null;
  try {
    const data = { mode: mode.value };
    if (props.experiment) {
      const { seed, applicants, samples } = props.experiment;
      Object.assign(data, { seed, applicants, samples });
    }
    const result = await api(endpoint.value, { method: "POST", data });
    if (version === revision) report.value = result;
  } catch (problem) {
    if (version === revision) error.value = problem.message;
  } finally {
    if (version === revision) busy.value = false;
  }
}
</script>

<template>
  <section class="detail-card team-analysis" :aria-label="heading">
    <div class="toolbar">
      <h2><span class="mark" aria-hidden="true">✦</span>{{ heading }}</h2>
      <div class="controls">
        <select v-model="mode" :disabled="disabled" aria-label="分析方式">
          <option value="deepseek" :disabled="!capabilities?.deepseek">DeepSeek{{ capabilities && !capabilities.deepseek ? '（未启用）' : '' }}</option>
          <option value="local" :disabled="!capabilities?.local">本地模型{{ capabilities && !capabilities.local ? '（未启用）' : '' }}</option>
          <option value="rules">规则分析</option>
        </select>
        <button type="button" class="action" :disabled="disabled" @click="analyze">
          {{ busy ? '分析中…' : mode === 'deepseek' ? '发送统计并分析' : report ? '重新分析' : '生成分析' }}
        </button>
      </div>
    </div>
    <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
    <p v-else-if="!capabilities" class="hint" role="status">正在检查可用模型…</p>
    <p v-else-if="mode === 'deepseek'" class="hint cloud">点击后将{{ experiment ? '模拟实验统计' : '岗位、时间和任务的汇总统计' }}发送给 DeepSeek。</p>
    <p v-else-if="!report && !busy" class="hint">
      {{ mode === 'local' ? (capabilities.model || '本地模型') + ' · ' : '规则分析 · ' }}
      {{ experiment ? '对比两种算法的岗位填补率和满编比例。' : '检查岗位空缺、共同时间和任务进度。' }}
    </p>
    <p v-if="busy" class="hint" role="status">正在分析{{ experiment ? '实验结果' : '招募和备赛进度' }}…</p>
    <div v-if="report" class="report" aria-live="polite">
      <div class="source" :class="{ fallback: report.source !== mode }">
        {{ report.source !== mode ? '已切换至' : '分析来源' }} · {{ resultLabel }}
      </div>
      <p v-if="report.notice" class="hint">{{ report.notice }}</p>
      <p class="summary">{{ report.summary }}</p>
      <p v-if="report.suggestion" class="summary">{{ report.suggestion }}</p>
      <dl v-if="report.metrics" class="metrics">
        <div><dt>岗位空缺</dt><dd>{{ report.metrics.vacancies }}</dd></div>
        <div><dt>待审核</dt><dd>{{ report.metrics.pending }}</dd></div>
        <div><dt>可填补</dt><dd>{{ report.metrics.fillable }}</dd></div>
        <div><dt>未完成任务</dt><dd>{{ report.metrics.unfinished }}</dd></div>
        <div :class="{ warning: report.metrics.overdue > 0 }"><dt>已逾期</dt><dd>{{ report.metrics.overdue }}</dd></div>
      </dl>
      <p v-if="report.metrics" class="time">共同空闲时段 <strong>{{ timeLabels || '暂无' }}</strong></p>
      <div class="recommendations">
        <div v-if="report.risks.length">
          <h3>需要关注</h3>
          <ul><li v-for="risk in report.risks" :key="risk">{{ risk }}</li></ul>
        </div>
        <div v-if="report.actions.length">
          <h3>下一步建议</h3>
          <ol><li v-for="action in report.actions" :key="action">{{ action }}</li></ol>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.team-analysis {
  min-width: 0;
  background: linear-gradient(130deg, #f1f4ff, white 45%);
  border-color: #d7dfff;
}
.ws .team-analysis { margin-top: 16px; }
.toolbar, .controls, h2 {
  display: flex;
  align-items: center;
  gap: 10px;
}
.toolbar { justify-content: space-between; flex-wrap: wrap; }
.team-analysis h2 { margin: 0; font-size: 19px; }
.mark {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: #e0e6ff;
  color: #4659e8;
}
.controls select {
  min-width: 0;
  padding: 9px;
  color: #354561;
  border: 1px solid #dce2ee;
  border-radius: 9px;
  background: white;
}
.controls button { white-space: nowrap; }
.hint, .time, .summary { margin-top: 12px; }
.hint, .time { font-size: 14px; color: #5a6780; }
.cloud, .fallback { color: #965611; }
.report { margin-top: 16px; }
.source { font-size: 13px; font-weight: 600; color: #3546c6; }
.source.fallback { color: #965611; }
.summary { font-size: 15px; color: #243250; white-space: pre-line; }
.metrics {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 8px;
  margin-top: 18px;
}
.metrics div { padding: 12px 8px; background: #f3f6fc; border-radius: 10px; text-align: center; }
.metrics dt { font-size: 13px; color: #5a6780; }
.metrics dd { font-size: 22px; color: #243250; font-weight: 600; }
.metrics .warning { background: #fff3ec; }
.warning dd { color: #b94d2b; }
.time strong { margin-left: 6px; color: #26375a; font-weight: 500; }
.recommendations {
  display: flex;
  gap: 20px;
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid #e1e6f0;
}
.recommendations > div { flex: 1; min-width: 0; }
.recommendations h3 { margin-bottom: 6px; color: #25365d; }
.recommendations ul, .recommendations ol { padding-left: 1.3em; color: #475570; }
.recommendations li + li { margin-top: 6px; }
.recommendations li::marker { color: #4659e8; }
@media (max-width: 620px) {
  .controls { width: 100%; flex-wrap: wrap; }
  .controls button { flex: 1; }
  .controls select { flex: 1; }
  .metrics { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .recommendations { flex-direction: column; gap: 14px; }
}
</style>
