<script setup>
import { nextTick, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { api } from "../api.js";
import { currentUser } from "../session.js";
import TeamAnalysis from "./TeamAnalysis.vue";

const route = useRoute();
const dialog = ref(null);
const selected = ref("");
const teams = ref([]);
const loading = ref(false);
const error = ref("");
const visible = ref(false);
let request = 0;

async function open(teamId = "") {
  const turn = ++request;
  selected.value = String(teamId);
  teams.value = [];
  visible.value = true;
  error.value = "";
  loading.value = !!currentUser.value;
  await nextTick();
  dialog.value.showModal();
  if (!currentUser.value) return;
  try {
    const { owned, applied } = await api("/mine");
    if (turn !== request) return;
    teams.value = [...owned, ...applied.filter(item => item.status === "APPROVED").map(item => item.team)];
    if (!selected.value && teams.value.length) selected.value = String(teams.value[0].id);
  } catch (problem) {
    if (turn === request) error.value = problem.message;
  } finally {
    if (turn === request) loading.value = false;
  }
}
function reset() {
  request++;
  visible.value = false;
}
watch([() => route.fullPath, () => currentUser.value?.username], () => dialog.value?.close());
defineExpose({ open });
</script>

<template>
  <dialog ref="dialog" class="analysis-center" aria-labelledby="analysis-heading" @close="reset">
    <div v-if="visible" class="center-body">
      <header>
        <h2 id="analysis-heading">AI 分析</h2>
        <button type="button" class="close" aria-label="关闭分析" @click="dialog.close()">×</button>
      </header>
      <p v-if="loading" role="status">正在加载你的队伍…</p>
      <template v-else>
        <p v-if="error" role="alert" class="notice notice-error">{{ error }}</p>
        <div v-if="teams.length" class="team-choice">
          <label for="analysis-team">分析对象</label>
          <select id="analysis-team" v-model="selected">
            <option v-for="team in teams" :key="team.id" :value="String(team.id)">{{ team.title }} · {{ team.competition }}</option>
            <option value="">模拟队伍（示例）</option>
          </select>
        </div>
        <p v-if="!selected" class="subtle">
          当前用模拟队伍演示。队长和已录取成员可以分析自己的队伍。
          <RouterLink v-if="!currentUser" :to="{ name: 'auth', query: { next: route.name === 'auth' ? '/' : route.fullPath } }">登录</RouterLink>
        </p>
        <TeamAnalysis :team-id="selected" />
      </template>
    </div>
  </dialog>
</template>

<style scoped>
.analysis-center {
  width: min(740px, calc(100vw - 24px));
  max-height: 90dvh;
  margin: auto;
  border: 0;
  border-radius: 20px;
  color: #192541;
  background: white;
  box-shadow: 0 24px 80px #15234835;
}
.analysis-center::backdrop { background: #19284766; backdrop-filter: blur(3px); }
.center-body { padding: 24px; display: grid; gap: 16px; }
header, .team-choice { display: flex; align-items: center; gap: 14px; }
header { justify-content: space-between; }
header h2 { font-size: 21px; }
.close {
  background: #f0f3fa;
  color: #51607a;
  border: 0;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  font-size: 24px;
  line-height: 1;
}
.team-choice select {
  flex: 1;
  min-width: 0;
  border: 1px solid #dce2ee;
  border-radius: 9px;
  background: white;
  color: inherit;
  padding: 9px;
}
.subtle a { color: #394cc8; margin-left: 6px; }
@media (max-width: 600px) {
  .center-body { padding: 14px; }
  .team-choice { flex-wrap: wrap; }
  .team-choice select { flex-basis: 100%; }
}
</style>
