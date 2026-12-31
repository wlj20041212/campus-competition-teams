<script setup>
import { computed, inject, onMounted, ref } from "vue";
import { api } from "../api.js";
import { currentUser } from "../session.js";
import { categoryIcons, statusLabels, teamStatus } from "../catalog.js";
import "../styles/pages/myActivities.css";

const tab = ref("owned");
const openAnalysis = inject("openAnalysis");
const dashboard = ref(null);
const error = ref("");
const items = computed(() => tab.value === "owned"
  ? (dashboard.value?.owned || []).map(team => ({ team, status: teamStatus(team) }))
  : (dashboard.value?.applied || []).map(({ team, status }) => ({ team, status: statusLabels[status] })));

onMounted(async () => {
  try {
    dashboard.value = await api("/mine");
  } catch (problem) {
    error.value = problem.message;
  }
});
</script>

<template>
  <div class="competition-dashboard my-activities-page my-act">
    <aside class="user-sidebar">
      <div class="avatar-wrap"><div class="avatar avatar-letter">{{ currentUser.name.charAt(0) }}</div></div>
      <h1 class="username">{{ currentUser.name }}</h1>
      <p class="user-bio">{{ currentUser.bio || currentUser.major || '校园队友' }}</p>
      <div v-if="dashboard" class="user-stats">
        <div class="stat-item"><div class="stat-value">{{ dashboard.owned.length }}</div><div class="stat-label">已发布</div></div>
        <div class="stat-item"><div class="stat-value">{{ dashboard.applied.length }}</div><div class="stat-label">已申请</div></div>
      </div>
      <div class="sidebar-actions">
        <RouterLink to="/profile/edit" class="btn btn-edit"><i class="fas fa-edit"></i> 编辑资料</RouterLink>
        <RouterLink to="/teams/new" class="btn btn-create"><i class="fas fa-plus"></i> 发布招募</RouterLink>
      </div>
    </aside>
    <main class="activities-main">
      <div class="activities-tabs" aria-label="招募和申请">
        <button class="tab-btn" :class="{ active: tab === 'owned' }" :aria-pressed="tab === 'owned'" type="button" @click="tab = 'owned'">我发布的</button>
        <button class="tab-btn" :class="{ active: tab === 'applied' }" :aria-pressed="tab === 'applied'" type="button" @click="tab = 'applied'">我申请的</button>
      </div>
      <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
      <p v-else-if="!dashboard" class="notice" role="status">正在加载…</p>
      <p v-else-if="!items.length" class="notice">{{ tab === 'owned' ? '还没有发布招募。' : '还没有提交申请。' }}</p>
      <div v-else class="activities-list">
        <article v-for="entry in items" :key="entry.team.id" class="activity-card">
          <div class="activity-icon"><i :class="categoryIcons[entry.team.category] || 'fas fa-trophy'"></i></div>
          <div class="activity-content">
            <h2 class="activity-title">{{ entry.team.title }}</h2>
            <div class="activity-meta"><span>{{ entry.team.competition }}</span><span>{{ entry.status }}</span><span>{{ entry.team.deadline }} 截止</span></div>
          </div>
          <div class="activity-actions">
            <button v-if="tab === 'owned' || entry.status === statusLabels.APPROVED" class="action secondary"
              type="button" @click="openAnalysis(entry.team.id)">✦ AI 分析</button>
            <RouterLink v-if="tab === 'owned' || entry.status === statusLabels.APPROVED"
              class="action" :to="{ name: 'workspace', params: { id: entry.team.id } }">备赛空间</RouterLink>
            <RouterLink class="action secondary" :to="{ name: 'detail', params: { id: entry.team.id } }">查看详情</RouterLink>
          </div>
        </article>
      </div>
    </main>
  </div>
</template>

<style scoped>
.my-act .activity-content { min-width: 0; overflow-wrap: anywhere; }
.my-act .activity-actions { justify-content: flex-end; }
@media (max-width: 740px) {
  .my-act .activity-actions { margin: 14px 0 0; flex-basis: 100%; justify-content: flex-start; }
  .my-act .activities-list .activity-card { flex-wrap: wrap; padding: 14px; }
  .my-act .activities-main { padding: 14px; }
  .my-act .tab-btn { padding: 12px 16px; }
}
</style>
