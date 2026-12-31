<script setup>
import { computed, onMounted, reactive, ref } from "vue";
import { api } from "../api.js";
import { teamStatus } from "../catalog.js";

const overview = ref(null);
const form = reactive({ username: "", purpose: "RESET" });
const accountTypes = { STUDENT: "学生", TEACHER: "教师", ADMIN: "管理员", LEGACY: "原有账号" };
const issued = ref(null);
const section = ref("accounts");
const keyword = ref("");
const loading = ref(true);
const busy = ref(false);
const error = ref("");
const notice = ref("");
const accounts = computed(() => overview.value?.accounts.filter(account =>
  [account.username, account.name, account.major, account.email || ""].some(value => matches(value))) || []);
const teams = computed(() => overview.value?.recruitments.filter(team =>
  [team.title, team.competition, team.ownerName].some(value => matches(value))) || []);

function matches(value) {
  return value.toLowerCase().includes(keyword.value.trim().toLowerCase());
}

async function load() {
  overview.value = await api("/admin");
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

async function run(action) {
  busy.value = true;
  error.value = "";
  notice.value = "";
  try {
    await action();
  } catch (problem) {
    error.value = problem.message;
  } finally {
    busy.value = false;
  }
}

function issueCode() {
  issued.value = null;
  return run(async () => { issued.value = await api("/admin/codes", { method: "POST", data: form }); });
}

function prepareReset(account) {
  form.username = account.username;
  issued.value = null;
  document.getElementById("code-username").focus();
}

function unlinkEmail(account) {
  if (!window.confirm("解除「" + account.username + "」的邮箱绑定？该账号将退出登录，下次登录时必须绑定邮箱。")) return;
  return run(async () => {
    await api("/admin/accounts/" + encodeURIComponent(account.username) + "/email", { method: "DELETE" });
    await load();
    notice.value = "邮箱已解绑，账号需重新验证邮箱。";
  });
}

function changeAccount(account) {
  const suspended = !account.suspended;
  if (!window.confirm((suspended ? "停用" : "恢复") + "账号「" + account.username + "」？")) return;
  return run(async () => {
    await api("/admin/accounts/" + account.username, { method: "PUT", data: { suspended } });
    await load();
    notice.value = suspended ? "账号已停用" : "账号已恢复";
  });
}

function moderate(team) {
  const hidden = !team.hidden;
  if (!window.confirm((hidden ? "下架" : "恢复展示") + "「" + team.title + "」？")) return;
  return run(async () => {
    await api("/admin/recruitments/" + team.id, { method: "PUT", data: { hidden } });
    await load();
    notice.value = hidden ? "招募已下架" : "招募已恢复展示";
  });
}
</script>

<template>
  <main class="panel-page admin-page">
    <header class="activity-create-header"><h1>管理后台</h1></header>
    <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
    <p v-if="notice" class="notice notice-success" role="status">{{ notice }}</p>
    <p v-if="loading" class="notice" role="status">正在加载后台…</p>
    <template v-else-if="overview">
      <section class="detail-card">
        <h2>账号找回</h2>
        <p>核实申请人的身份后，将一次性重置码交给账号本人。</p>
        <form class="stack-form admin-code-form" @submit.prevent="issueCode">
          <label for="code-username">需要重置密码的账号</label>
          <input id="code-username" v-model.trim="form.username" required maxlength="32" />
          <button class="action" type="submit" :disabled="busy">生成一次性重置码</button>
        </form>
        <div v-if="issued" class="notice notice-success admin-issued" role="status">
          <label for="issued-code">{{ issued.username }} 的重置码</label>
          <input id="issued-code" :value="issued.code" readonly @focus="$event.target.select()" />
          <p>有效期至 {{ issued.expiresAt.replace('T', ' ') }}。请现在复制，离开页面后可重新签发。</p>
        </div>
      </section>
      <section class="detail-card">
        <div class="activities-tabs" aria-label="管理类型">
          <button class="action secondary" type="button" :aria-pressed="section === 'accounts'"
            @click="section = 'accounts'; keyword = ''">账号管理（{{ overview.accounts.length }}）</button>
          <button class="action secondary" type="button" :aria-pressed="section === 'teams'"
            @click="section = 'teams'; keyword = ''">招募管理（{{ overview.recruitments.length }}）</button>
        </div>
        <div class="stack-form admin-filter">
          <label for="admin-keyword">{{ section === 'accounts' ? '搜索账号、姓名或邮箱' : '搜索招募或赛事' }}</label>
          <input id="admin-keyword" v-model="keyword" type="search" />
        </div>
        <template v-if="section === 'accounts'">
          <p v-if="!accounts.length" class="notice">没有符合条件的账号。</p>
          <article v-for="account in accounts" :key="account.username" class="admin-entry">
            <div>
              <h3>{{ account.name }}</h3>
              <p class="subtle">{{ account.username }}<template v-if="account.major"> · {{ account.major }}</template>
                · {{ account.admin ? '管理员' : accountTypes[account.accountType] || '原有账号' }}
                · {{ account.suspended ? '已停用' : '正常' }}
              </p>
              <p v-if="!account.admin" class="subtle email-info">{{ account.email || '待绑定邮箱' }}</p>
            </div>
            <div class="candidate-actions">
              <button type="button" class="text-button" :disabled="busy" @click="prepareReset(account)">签发重置码</button>
              <button v-if="!account.admin && account.email" type="button" class="text-button"
                :disabled="busy" @click="unlinkEmail(account)">解绑邮箱</button>
              <button v-if="!account.admin" type="button" class="action secondary" :disabled="busy" @click="changeAccount(account)">
                {{ account.suspended ? '恢复账号' : '停用账号' }}
              </button>
            </div>
          </article>
        </template>
        <template v-else>
          <p v-if="!teams.length" class="notice">没有符合条件的招募。</p>
          <article v-for="team in teams" :key="team.id" class="admin-entry">
            <div>
              <h3><RouterLink :to="{ name: 'detail', params: { id: team.id } }">{{ team.title }}</RouterLink></h3>
              <p class="subtle">{{ team.competition }} · {{ team.ownerName }} · {{ teamStatus(team) }}</p>
            </div>
            <button type="button" class="action secondary" :disabled="busy" @click="moderate(team)">
              {{ team.hidden ? '恢复展示' : '下架招募' }}
            </button>
          </article>
        </template>
      </section>
    </template>
  </main>
</template>

<style scoped>
.email-info { overflow-wrap: anywhere; }
.admin-entry > div { min-width: 0; }
</style>
