<script setup>
import { onMounted, onUnmounted, provide, ref, watch } from "vue";
import AnalysisCenter from "./components/AnalysisCenter.vue";
import { useRoute, useRouter } from "vue-router";
import { api } from "./api.js";
import { currentUser, refreshUnread, unreadNotices } from "./session.js";

const route = useRoute();
const router = useRouter();
const searchKeyword = ref("");
const logoutError = ref("");
const analysisCenter = ref(null);
function openAnalysis(teamId) {
  analysisCenter.value.open(teamId);
}
provide("openAnalysis", openAnalysis);
watch(() => route.query.keyword, keyword => { searchKeyword.value = String(keyword || ""); }, { immediate: true });
watch([() => route.fullPath, () => currentUser.value?.username], refreshUnread, { immediate: true });
watch(currentUser, user => {
  if (!user && route.meta.login) router.replace({ name: "auth", query: { next: route.fullPath } });
});
let notificationTimer;
onMounted(() => { notificationTimer = setInterval(refreshUnread, 30000); });
onUnmounted(() => clearInterval(notificationTimer));

function handleSearch() {
  router.push({ name: "home", query: { keyword: searchKeyword.value.trim() || undefined }, hash: "#plaza" });
}
async function logout() {
  logoutError.value = "";
  try {
    await api("/session/logout", { method: "POST", data: {} });
    currentUser.value = null;
    await router.push({ name: "home" });
  } catch (error) {
    logoutError.value = error.message;
  }
}
</script>

<template>
  <div class="app-container competition-app">
    <header class="main-header">
      <RouterLink class="logo" to="/"><i class="fas fa-cloud"></i><span>云竞</span></RouterLink>
      <nav class="header-nav primary-nav" aria-label="主导航">
        <RouterLink class="nav-item" to="/">招募广场</RouterLink>
        <RouterLink class="nav-item" to="/mine">我的组队</RouterLink>
        <RouterLink class="nav-item" to="/experiments">匹配实验</RouterLink>
        <button class="nav-item nav-button ai-entry" type="button" @click="openAnalysis()">✦ AI 分析</button>
      </nav>
      <form class="search-bar" role="search" @submit.prevent="handleSearch">
        <button type="submit" class="search-submit" aria-label="搜索"><i class="fas fa-search"></i></button>
        <input type="search" placeholder="搜索竞赛、队伍或岗位" aria-label="搜索竞赛、队伍或岗位" v-model="searchKeyword" />
      </form>
      <nav class="header-nav account-nav" aria-label="账号操作">
        <RouterLink class="nav-item publish-link" to="/teams/new">＋ 发布招募</RouterLink>
        <RouterLink v-if="currentUser" class="nav-item" to="/notifications">
          <span>消息<span v-if="unreadNotices" class="unread-badge"> {{ unreadNotices > 99 ? '99+' : unreadNotices }}</span></span>
        </RouterLink>
        <RouterLink v-if="currentUser?.admin" class="nav-item" to="/admin">管理后台</RouterLink>
        <RouterLink v-if="currentUser" class="nav-item profile-link" to="/profile/edit"><b>{{ currentUser.name.charAt(0) }}</b><span>{{ currentUser.name }}</span></RouterLink>
        <button v-if="currentUser" type="button" class="nav-item nav-button" @click="logout">退出</button>
        <RouterLink v-else class="nav-item" :to="route.name === 'auth' ? '/auth' : { name: 'auth', query: { next: route.fullPath } }">登录</RouterLink>
      </nav>
    </header>
    <p v-if="logoutError" class="notice notice-error" role="alert">{{ logoutError }}</p>
    <RouterView />
    <AnalysisCenter ref="analysisCenter" />
  </div>
</template>

<style scoped>
.competition-app .header-nav .ai-entry {
  color: #3546c6;
  background: #e6ebff;
  border-radius: 10px;
  padding: 7px 12px;
  font-weight: 600;
  align-self: center;
}
.competition-app .header-nav .ai-entry:hover { background: #dce3ff; opacity: 1; }
@media (min-width: 921px) and (max-width: 1150px) {
  .competition-app .main-header { gap: 16px; }
  .competition-app .header-nav { gap: 14px; }
  .competition-app .profile-link span { display: none; }
}
@media (max-width: 650px) {
  .competition-app .primary-nav { gap: 8px; justify-content: space-between; }
  .competition-app .header-nav .ai-entry { padding: 6px 9px; }
}
</style>
