<script setup>
import { ref, watch } from "vue";
import { api } from "../api.js";
import { currentUser } from "../session.js";
import "../styles/pages/myActivities.css";

const props = defineProps({ username: { type: String, required: true } });
const member = ref(null);
const error = ref("");

watch(() => props.username, async (username, oldUsername, onCleanup) => {
  let active = true;
  onCleanup(() => { active = false; });
  member.value = null;
  error.value = "";
  try {
    const profile = await api("/members/" + encodeURIComponent(username));
    if (active) member.value = profile;
  } catch (problem) {
    if (active) error.value = problem.message;
  }
}, { immediate: true });
</script>

<template>
  <main class="competition-dashboard my-activities-page">
    <p v-if="error" role="alert" class="notice notice-error">{{ error }}</p>
    <p v-else-if="!member" class="notice" role="status">正在加载资料…</p>
    <template v-else>
      <aside class="user-sidebar">
        <div class="avatar-wrap"><div class="avatar avatar-letter">{{ member.name.charAt(0) }}</div></div>
        <h1 class="username">{{ member.name }}</h1>
        <p class="user-bio">{{ member.major || (member.accountType === 'TEACHER' ? '院系暂未填写' : '专业暂未填写') }}</p>
        <p v-if="member.accountType === 'STUDENT' || member.accountType === 'TEACHER'" class="verified-label">
          {{ member.accountType === 'STUDENT' ? '学生' : '教师' }} · 本人填写
        </p>
        <p v-if="member.verified" class="verified-label">已通过校园验证</p>
        <RouterLink v-if="currentUser?.username === member.username" class="action secondary" to="/profile/edit">编辑资料</RouterLink>
      </aside>
      <div class="main-content member-content">
        <section class="profile-header"><h2>用户档案</h2></section>
        <section class="profile-section">
          <h3>关于</h3>
          <p class="preserve-lines">{{ member.bio || '暂未填写个人简介。' }}</p>
        </section>
        <section class="profile-section">
          <h3>技能标签</h3>
          <div class="tags-container">
            <span v-for="(skill, index) in member.skills" :key="skill" class="tag"
              :class="index % 2 ? 'tag-blue' : 'tag-green'">{{ skill }}</span>
            <p v-if="!member.skills.length" class="subtle">暂未填写技能。</p>
          </div>
        </section>
      </div>
    </template>
  </main>
</template>
