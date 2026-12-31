<script setup>
import { reactive, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import AvailabilityPicker from "../components/AvailabilityPicker.vue";
import { api } from "../api.js";
import { parseSkills } from "../catalog.js";
import { currentUser } from "../session.js";

const route = useRoute();
const router = useRouter();
const form = reactive({
  name: currentUser.value.name, major: currentUser.value.major,
  bio: currentUser.value.bio, skills: currentUser.value.skills.join("，"), slots: [...currentUser.value.slots]
});
const busy = ref(false);
const error = ref("");
const saved = ref(false);
async function submit() {
  busy.value = true;
  error.value = "";
  saved.value = false;
  try {
    currentUser.value = await api("/profile", { method: "PUT", data: { ...form, skills: parseSkills(form.skills) } });
    saved.value = true;
    const next = route.query.next;
    if (typeof next === "string" && /^\/teams\/\d+$/.test(next)) await router.replace(next);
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
      <h1>编辑个人资料</h1>
      <p v-if="currentUser.email" class="subtle">
        已绑定 {{ currentUser.email }} · 更换邮箱请联系管理员解绑，再登录验证新邮箱。
      </p>
      <form class="stack-form" @submit.prevent="submit" @input="saved = false">
        <label for="profile-name">姓名</label>
        <input id="profile-name" v-model="form.name" required maxlength="32" />
        <label for="profile-major">{{ currentUser.accountType === 'TEACHER' ? '院系' : '专业' }}</label>
        <input id="profile-major" v-model="form.major" maxlength="60" />
        <label for="profile-bio">个人简介</label>
        <textarea id="profile-bio" v-model="form.bio" rows="3" maxlength="300"></textarea>
        <label for="profile-skills">技能</label>
        <input id="profile-skills" v-model="form.skills" maxlength="320" placeholder="用逗号分隔，例如：Vue，Figma" />
        <h2>每周空闲时段</h2>
        <AvailabilityPicker v-model="form.slots" />
        <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
        <p v-if="saved" class="notice notice-success" role="status">资料已保存</p>
        <div class="candidate-actions">
          <button type="submit" class="action" :disabled="busy">保存资料</button>
          <RouterLink class="action secondary" :to="{ name: 'profile', params: { username: currentUser.username } }">查看个人主页</RouterLink>
        </div>
      </form>
    </section>
  </main>
</template>
