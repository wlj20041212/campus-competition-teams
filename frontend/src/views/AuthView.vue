<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api } from "../api.js";
import { currentUser } from "../session.js";

const route = useRoute();
const router = useRouter();
const form = reactive({ username: "", password: "", name: "", major: "", code: "", email: "", accountType: "STUDENT" });
const mode = ref("login");
const registering = computed(() => mode.value === "register");
const binding = computed(() => mode.value === "bind");
const verifying = computed(() => registering.value || binding.value);
const student = computed(() => form.accountType === "STUDENT");
const title = computed(() => ({
  login: "登录云竞", register: "注册云竞账号", reset: "重置密码", bind: "绑定邮箱"
})[mode.value]);
const busy = ref(false);
const sending = ref(false);
const countdown = ref(0);
const usernameInput = ref(null);
const emailInput = ref(null);
const error = ref("");
const notice = ref("");
let timer;

watch(() => route.name, name => choose(name === "bind-email" ? "bind" : "login"), { immediate: true });
watch([() => form.username, () => form.email, () => form.accountType], () => {
  if (!verifying.value) return;
  notice.value = "";
  form.code = "";
});
onBeforeUnmount(() => clearInterval(timer));

function choose(nextMode) {
  mode.value = nextMode;
  form.password = "";
  form.email = "";
  form.code = "";
  error.value = "";
  notice.value = "";
}

async function sendCode() {
  if (registering.value && !usernameInput.value.reportValidity()) return;
  if (!emailInput.value.reportValidity()) return;
  sending.value = true;
  error.value = "";
  notice.value = "";
  try {
    const data = binding.value ? { email: form.email } :
      { username: form.username, accountType: form.accountType, email: form.email };
    await api(binding.value ? "/profile/email-code" : "/email-code", { method: "POST", data });
    form.code = "";
    notice.value = "验证码已发送，请在 5 分钟内填写。";
    countdown.value = 60;
    timer = setInterval(() => {
      countdown.value--;
      if (!countdown.value) clearInterval(timer);
    }, 1000);
  } catch (problem) {
    error.value = problem.message;
  } finally {
    sending.value = false;
  }
}

async function submit() {
  if (busy.value || sending.value) return;
  error.value = "";
  busy.value = true;
  try {
    if (mode.value === "reset") {
      await api("/session/reset", { method: "POST", data: { username: form.username, password: form.password, code: form.code } });
      choose("login");
      notice.value = "密码已重置，请使用新密码登录。";
      return;
    }
    if (binding.value) {
      currentUser.value = await api("/profile/email", { method: "PUT", data: { email: form.email, code: form.code } });
    } else if (registering.value) {
      currentUser.value = await api("/members", { method: "POST", data: { ...form } });
    } else {
      currentUser.value = await api("/session", { method: "POST", data: { username: form.username, password: form.password } });
    }
    const next = route.query.next;
    const validNext = typeof next === "string" && /^\/(?![\/\\])/.test(next)
      && !["auth", "bind-email"].includes(router.resolve(next).name);
    await router.replace(validNext ? next : "/");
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
        <p v-if="binding" class="subtle">账号 {{ currentUser?.username }} 需要绑定邮箱后才能继续使用。</p>
        <template v-if="registering">
          <label for="account-type">身份</label>
          <select id="account-type" v-model="form.accountType" :disabled="sending || busy">
            <option value="STUDENT">学生</option>
            <option value="TEACHER">教师</option>
          </select>
        </template>
        <template v-if="!binding">
          <label for="username">{{ registering ? (student ? '学号' : '工号') : '学号、工号或已有账号' }}</label>
          <input id="username" ref="usernameInput" v-model.trim="form.username" required maxlength="32" autocomplete="username"
            :disabled="sending || busy" :inputmode="registering && student ? 'numeric' : 'text'"
            :pattern="registering ? (student ? '[0-9]{4,32}' : '[a-zA-Z0-9]{3,32}') : undefined"
            :placeholder="registering ? (student ? '4–32 位数字' : '3–32 位字母或数字') : ''" />
          <label for="password">{{ mode === 'reset' ? '新密码' : '密码' }}</label>
          <input id="password" v-model="form.password" required :minlength="mode === 'login' ? undefined : 8"
            type="password" :autocomplete="mode === 'login' ? 'current-password' : 'new-password'" />
        </template>
        <template v-if="registering">
          <label for="name">姓名</label>
          <input id="name" v-model="form.name" required maxlength="32" autocomplete="name" />
          <label for="major">{{ student ? '专业' : '院系' }}（选填）</label>
          <input id="major" v-model="form.major" maxlength="60" />
        </template>
        <template v-if="verifying">
          <label for="account-email">邮箱</label>
          <input id="account-email" ref="emailInput" v-model.trim="form.email" type="email" required
            autocomplete="email" maxlength="254" :disabled="sending || busy" placeholder="每个邮箱只能绑定一个账号" />
          <label for="email-code">邮箱验证码</label>
          <div class="code-row">
            <input id="email-code" v-model.trim="form.code" required autocomplete="one-time-code"
              inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="6 位验证码" />
            <button type="button" class="action secondary" :disabled="busy || sending || countdown > 0" @click="sendCode">
              {{ sending ? '发送中…' : countdown ? countdown + ' 秒后重发' : '发送验证码' }}
            </button>
          </div>
          <p class="subtle">更换邮箱请联系管理员解绑，再登录验证新邮箱。</p>
        </template>
        <template v-if="mode === 'reset'">
          <label for="account-code">一次性重置码</label>
          <input id="account-code" v-model.trim="form.code" required maxlength="80" autocomplete="one-time-code" />
          <p class="subtle">请向平台管理员领取与你的账号绑定的代码。</p>
        </template>
        <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
        <p v-if="notice" class="notice notice-success" role="status">{{ notice }}</p>
        <button class="action" type="submit" :disabled="busy || sending">{{ {login:'登录',register:'注册并绑定',reset:'保存新密码',bind:'确认绑定'}[mode] }}</button>
        <div v-if="mode === 'login'" class="row-title auth-links">
          <button class="text-button" type="button" :disabled="busy" @click="choose('register')">没有账号，去注册</button>
          <button class="text-button" type="button" :disabled="busy" @click="choose('reset')">忘记密码</button>
        </div>
        <button v-else-if="!binding" class="text-button" type="button" :disabled="busy || sending" @click="choose('login')">返回登录</button>
      </form>
    </section>
  </main>
</template>

<style scoped>
.stack-form select {
  background: white;
  border: 1px solid #dce2ee;
  border-radius: 9px;
  padding: 10px 12px;
  font: inherit;
  color: inherit;
}
.code-row { display: flex; gap: 8px; }
.code-row input { min-width: 0; flex: 1; }
.code-row .action { margin: 0; white-space: nowrap; padding: 8px 12px; }
</style>
