<script setup>
import { computed, reactive, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api } from "../api.js";
import { currentUser } from "../session.js";

const route = useRoute();
const router = useRouter();
const form = reactive({ username: "", password: "", name: "", major: "", code: "" });
const mode = ref("login");
const title = computed(() => ({
  login: "登录云竞", register: "注册云竞账号", reset: "重置密码"
})[mode.value]);
const busy = ref(false);
const error = ref("");
const notice = ref("");

function choose(nextMode) {
  mode.value = nextMode;
  form.password = "";
  form.code = "";
  error.value = "";
  notice.value = "";
}

async function submit() {
  error.value = "";
  busy.value = true;
  try {
    if (mode.value === "reset") {
      await api("/session/reset", { method: "POST", data: { username: form.username, password: form.password, code: form.code } });
      choose("login");
      notice.value = "密码已重置，请使用新密码登录。";
      return;
    }
    currentUser.value = mode.value === "register"
      ? await api("/members", { method: "POST", data: {
        username: form.username, password: form.password, name: form.name, major: form.major, inviteCode: form.code
      } })
      : await api("/session", { method: "POST", data: { username: form.username, password: form.password } });
    const next = route.query.next;
    await router.replace(typeof next === "string" && /^\/(?![\/\\])/.test(next) && router.resolve(next).name !== "auth" ? next : "/");
  } catch (problem) {
    error.value = problem.message;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <main class="panel-page login-page">
    <div class="login-photo"><strong>云竞</strong><p>找到队友，一起完成参赛作品。</p></div>
    <section class="detail-card">
      <h1>{{ title }}</h1>
      <form class="stack-form" @submit.prevent="submit">
        <label for="username">账号</label>
        <input id="username" v-model="form.username" required maxlength="32" autocomplete="username" />
        <label for="password">{{ mode === 'reset' ? '新密码' : '密码' }}</label>
        <input id="password" v-model="form.password" required :minlength="mode === 'login' ? undefined : 8"
          type="password" :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" />
        <template v-if="mode === 'register'">
          <label for="name">姓名</label>
          <input id="name" v-model="form.name" required maxlength="32" autocomplete="name" />
          <label for="major">专业（选填）</label>
          <input id="major" v-model="form.major" maxlength="60" />
        </template>
        <template v-if="mode !== 'login'">
          <label for="account-code">{{ mode === 'register' ? '校园邀请码' : '一次性重置码' }}</label>
          <input id="account-code" v-model.trim="form.code" required maxlength="80" autocomplete="one-time-code" />
          <p class="subtle">请向平台管理员领取与你的账号绑定的代码。</p>
        </template>
        <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
        <p v-if="notice" class="notice notice-success" role="status">{{ notice }}</p>
        <button class="action" type="submit" :disabled="busy">{{ {login:'登录',register:'注册',reset:'保存新密码'}[mode] }}</button>
        <div v-if="mode === 'login'" class="row-title auth-links">
          <button class="text-button" type="button" :disabled="busy" @click="choose('register')">没有账号，去注册</button>
          <button class="text-button" type="button" :disabled="busy" @click="choose('reset')">忘记密码</button>
        </div>
        <button v-else class="text-button" type="button" :disabled="busy" @click="choose('login')">返回登录</button>
      </form>
    </section>
  </main>
</template>
