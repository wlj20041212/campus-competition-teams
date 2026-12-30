<script setup>
import { onMounted, ref } from "vue";
import { api } from "../api.js";
import { unreadNotices } from "../session.js";

const notices = ref([]);
const loading = ref(true);
const busy = ref(false);
const error = ref("");

async function load() {
  const inbox = await api("/notifications");
  notices.value = inbox.notices;
  unreadNotices.value = inbox.unread;
}

onMounted(async () => {
  try {
    await load();
  } catch (problem) {
    error.value = problem.message;
  } finally {
    loading.value = false;
  }
});

async function markRead(id) {
  error.value = "";
  busy.value = true;
  try {
    const path = id ? "/notifications/" + id + "/read" : "/notifications/read-all";
    await api(path, { method: "POST", data: {} });
    await load();
  } catch (problem) {
    error.value = problem.message;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <main class="panel-page">
    <section class="detail-card">
      <div class="row-title">
        <h1>消息中心</h1>
        <button class="action secondary" type="button" :disabled="busy || !unreadNotices" @click="markRead()">全部标为已读</button>
      </div>
      <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
      <p v-if="loading" class="notice" role="status">正在加载消息…</p>
      <p v-else-if="!notices.length && !error" class="notice">暂无消息。</p>
      <ol v-else class="notification-list">
        <li v-for="notice in notices" :key="notice.id" class="notification-item" :class="{ 'notice-unread': !notice.seen }">
          <div class="row-title">
            <h2>{{ notice.title }} <span v-if="!notice.seen" class="unread-label">未读</span></h2>
            <time :datetime="notice.createdAt" class="subtle">{{ notice.createdAt.replace('T', ' ').slice(0, 16) }}</time>
          </div>
          <p>{{ notice.content }}</p>
          <div class="candidate-actions">
            <RouterLink v-if="notice.teamId" class="action secondary" :to="{ name: notice.title.startsWith('备赛') ? 'workspace' : 'detail', params: { id: notice.teamId } }">
              {{ notice.title.startsWith('备赛') ? '进入备赛空间' : '查看招募' }}
            </RouterLink>
            <button v-if="!notice.seen" class="text-button" type="button" :disabled="busy" @click="markRead(notice.id)">标为已读</button>
          </div>
        </li>
      </ol>
    </section>
  </main>
</template>
