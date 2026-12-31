<script setup>
import { computed, nextTick, ref, watch } from "vue";
import { api } from "../api.js";
import { slotLabel, today } from "../catalog.js";
import { currentUser } from "../session.js";
import TeamAnalysis from "../components/TeamAnalysis.vue";

const props = defineProps({ id: { type: String, required: true } });
const states = [
  { code: "TODO", label: "待办", color: "#7783a0", empty: "还没有待办任务" },
  { code: "DOING", label: "进行中", color: "#485ce5", empty: "开始任务后会显示在这里" },
  { code: "DONE", label: "已完成", color: "#129579", empty: "完成的任务会汇总到这里" }
];
const board = ref(null);
const busy = ref(false);
const error = ref("");
const editor = ref(null);
const draft = ref(null);
const message = ref("");
const mine = ref(false);
const me = computed(() => currentUser.value?.username);
const captain = computed(() => me.value === board.value?.owner);
const manager = computed(() => captain.value && !board.value?.hidden);
const done = computed(() => board.value.tasks.filter(t => t.status === "DONE").length);
const percent = computed(() => Math.round(done.value * 100 / (board.value.tasks.length || 1)));
const overdue = t => t.status !== "DONE" && t.dueDate < today();
const active = username => board.value.members.some(m => m.username === username);
const columns = computed(() => states.map(s => ({
  ...s, tasks: board.value.tasks.filter(t => t.status === s.code && (!mine.value || me.value === t.assignee))
})));

let revision = 0;
async function request(path = "", method = "GET", data) {
  const turn = ++revision;
  error.value = "";
  busy.value = true;
  try {
    const next = await api("/teams/" + props.id + "/workspace" + path, { method, data });
    if (turn !== revision) return false;
    board.value = next;
    return true;
  } catch (e) {
    if (turn !== revision) return false;
    if ([401, 403, 404].includes(e.status)) {
      editor.value?.close();
      board.value = null;
    }
    error.value = e.message;
    return false;
  } finally {
    if (turn === revision) busy.value = false;
  }
}
watch(() => props.id, () => {
  editor.value?.close();
  board.value = draft.value = null;
  message.value = "";
  mine.value = false;
  request();
}, { immediate: true });

async function edit(task) {
  error.value = "";
  draft.value = task ? { ...task } : {
    title: "", details: "", assignee: me.value, dueDate: today(), status: "TODO"
  };
  if (!active(draft.value.assignee)) draft.value.assignee = "";
  await nextTick();
  editor.value.showModal();
}
async function save({ id, title, details, assignee, dueDate, status, version }) {
  const ok = await request(id ? "/tasks/" + id : "/tasks", id ? "PUT" : "POST",
    { title, details, assignee, dueDate, status, version });
  if (ok) {
    editor.value.close();
    if (assignee !== me.value) mine.value = false;
  }
}
function change(task, select) {
  const status = select.value;
  select.value = task.status;
  save({ ...task, status });
}
async function remove(task) {
  if (!window.confirm("确定删除任务「" + task.title + "」？")) return;
  if (await request("/tasks/" + task.id + "?version=" + task.version, "DELETE")) editor.value.close();
}
async function send() {
  if (await request("/messages", "POST", { content: message.value })) message.value = "";
}
</script>

<template>
  <main class="ws">
    <div class="ws-row ws-breadcrumb">
      <RouterLink :to="{ name: 'detail', params: { id } }">← 返回队伍详情</RouterLink>
      <span>/</span> 备赛空间
      <button class="ws-right" :disabled="busy" @click="request()">↻ 刷新看板</button>
    </div>
    <p v-if="busy && !board" role="status">正在加载备赛空间…</p>
    <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
    <template v-if="board">
      <section class="ws-banner">
        <div>
          <div class="ws-kicker">{{ board.competition }}</div>
          <h1>{{ board.title }}</h1>
          <p>全队 {{ board.members.length }} 人 · 共同空闲 {{ board.slots.map(slotLabel).join("、") || "待确定" }}</p>
        </div>
        <div class="ws-progress ws-row">
          <div class="ws-ring" :style="{ '--pct': percent + '%' }"><strong>{{ percent }}%</strong></div>
          <div>
            <strong>已完成 {{ done }} / {{ board.tasks.length }} 项</strong>
            <p>{{ board.tasks.filter(overdue).length }} 项已逾期</p>
          </div>
        </div>
      </section>
      <p v-if="board.hidden" class="notice">招募已下架，备赛空间暂时只读。</p>
      <TeamAnalysis :team-id="id" :refresh-key="revision" />

      <div class="ws-row ws-tools">
        <h2>任务看板</h2>
        <label class="ws-right"><input type="checkbox" v-model="mine" /> 只看我的</label>
        <button v-if="manager" class="ws-primary" :disabled="busy" @click="edit()">＋ 新建任务</button>
      </div>
      <section class="ws-board" aria-label="任务进度">
        <article class="ws-lane" v-for="column in columns" :key="column.code" :style="{ '--lane': column.color }">
          <h3 class="ws-row">{{ column.label }} <small>{{ column.tasks.length }}</small></h3>
          <section class="ws-task" v-for="t in column.tasks" :key="t.id">
            <div class="ws-row">
              <h4>{{ t.title }}</h4>
              <button v-if="manager" :disabled="busy" class="ws-right" @click="edit(t)">编辑</button>
            </div>
            <p v-if="t.details" class="ws-lines">{{ t.details }}</p>
            <div class="ws-row ws-meta">
              <span class="ws-avatar">{{ t.name.charAt(0) }}</span>
              <span>{{ t.name }}</span>
              <time class="ws-right" :datetime="t.dueDate" :class="{ 'ws-alert': overdue(t) }">
                {{ t.dueDate }} {{ overdue(t) ? "已逾期" : "截止" }}
              </time>
            </div>
            <p v-if="!active(t.assignee)" class="ws-alert">负责人已退队，请队长重新指派。</p>
            <select v-else-if="!board.hidden && (captain || t.assignee === me)" :aria-label="t.title + '的进度'"
              :value="t.status" :disabled="busy" @change="change(t, $event.target)">
              <option v-for="s in states" :key="s.code" :value="s.code">{{ s.label }}</option>
            </select>
          </section>
          <div v-if="!column.tasks.length" class="ws-empty">
            <svg width="48" height="42" viewBox="0 0 48 42" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <rect x="11" y="6" width="26" height="31" rx="4" fill="white"/>
              <path d="M19 4h10v5H19z" fill="white"/>
              <path v-if="column.code === 'TODO'" d="M17 17h14m-14 5h14m-14 5h8"/>
              <g v-else-if="column.code === 'DOING'"><circle cx="24" cy="22" r="8"/><path d="M24 17v5l3 2"/></g>
              <path v-else d="M17 21l5 5 9-10" stroke-width="2.5"/>
            </svg>
            <p>{{ column.empty }}</p>
            <button v-if="manager && column.code === 'TODO'" :disabled="busy" @click="edit()">＋ 添加待办</button>
          </div>
        </article>
      </section>

      <div class="ws-bottom">
        <section class="ws-box">
          <div class="ws-row"><h2>队内动态</h2><small>最近 50 条 · 仅队内可见</small></div>
          <form v-if="!board.hidden" @submit.prevent="send" class="ws-row ws-message">
            <textarea v-model="message" rows="2" maxlength="500" required placeholder="同步进展，或和队友约个讨论时间…" aria-label="队内留言" :disabled="busy"></textarea>
            <button class="ws-primary" :disabled="busy || !message.trim()">发送留言</button>
          </form>
          <div class="ws-feed">
            <p v-if="!board.feed.length">任务变动和队友留言会显示在这里。</p>
            <article v-for="item in board.feed" :key="item.id">
              <div class="ws-row"><strong>{{ item.name }}</strong><small>{{ item.message ? "留言" : "任务动态" }}</small>
                <time class="ws-right" :datetime="item.createdAt">{{ item.createdAt.slice(0, 16).replace("T", " ") }}</time>
              </div>
              <p class="ws-lines">{{ item.content }}</p>
            </article>
          </div>
        </section>
        <section class="ws-box">
          <h2>队伍分工</h2>
          <div class="ws-row ws-member" v-for="m in board.members" :key="m.username">
            <span class="ws-avatar">{{ m.name.charAt(0) }}</span>
            <div>
              <RouterLink :to="{ name: 'profile', params: { username: m.username } }">{{ m.name }}</RouterLink>
              <p>{{ m.role }}</p>
            </div>
            <span class="ws-right">{{ board.tasks.filter(t => t.assignee === m.username && t.status !== 'DONE').length }} 项未完成</span>
          </div>
        </section>
      </div>
    </template>

    <dialog ref="editor" aria-labelledby="ws-edit-title" @close="draft = null" @cancel="busy && $event.preventDefault()">
      <form v-if="draft && board" @submit.prevent="save(draft)">
        <h2 id="ws-edit-title">{{ draft.id ? "编辑任务" : "新建任务" }}</h2>
        <label>任务标题<input v-model.trim="draft.title" autofocus required maxlength="80" placeholder="如，完成作品演示视频" /></label>
        <label>任务说明（选填）<textarea v-model="draft.details" rows="3" maxlength="600" placeholder="补充具体要求或验收标准"></textarea></label>
        <label>负责人<select v-model="draft.assignee" required>
          <option value="" disabled>选择在队成员</option>
          <option v-for="m in board.members" :key="m.username" :value="m.username">{{ m.name }} · {{ m.role }} ({{ m.username }})</option>
        </select></label>
        <div class="ws-row">
          <label>截止日期<input v-model="draft.dueDate" type="date" :min="draft.id ? undefined : today()" required /></label>
          <label>进度<select v-model="draft.status">
            <option v-for="s in states" :key="s.code" :value="s.code">{{ s.label }}</option>
          </select></label>
        </div>
        <p v-if="error" class="ws-alert" role="alert">{{ error }}</p>
        <div class="ws-row">
          <button v-if="draft.id" class="ws-alert" type="button" :disabled="busy" @click="remove(draft)">删除任务</button>
          <button class="ws-right" type="button" :disabled="busy" @click="editor.close()">取消</button>
          <button class="ws-primary" :disabled="busy">{{ draft.id ? "保存修改" : "创建任务" }}</button>
        </div>
      </form>
    </dialog>
  </main>
</template>

<style scoped>
.ws { --ink:#192745; --muted:#60708c; --accent:#4659e8; --rule:#e1e7f2; width:min(100%,1180px); margin:26px auto 60px; color:var(--ink); overflow-wrap:anywhere; line-height:1.55; }
.ws h1 { font-size:clamp(23px,3vw,31px); margin:4px 0; line-height:1.4; }
.ws h2 { font-size:20px; letter-spacing:.02em; }
.ws h3 { font-size:15px; }
.ws h4 { flex:1; font-size:15px; }
.ws p, .ws small, .ws time { color:var(--muted); }
.ws time, .ws small { font-size:12px; }
.ws a { color:var(--ink); text-decoration:none; }
.ws a:hover { color:var(--accent); }
.ws button { cursor:pointer; padding:3px 0; color:var(--accent); background:none; border:0; font:inherit; font-size:13px; font-weight:600; }
.ws button:hover { color:#2634a2; }
.ws .ws-primary { color:white; background:var(--accent); border-radius:10px; padding:10px 16px; box-shadow:0 4px 10px #4659e825; }
.ws .ws-primary:hover { background:#394bdb; color:white; }
.ws button:disabled { opacity:.55; cursor:default; }
.ws-row { display:flex; flex-wrap:wrap; align-items:center; gap:10px; }
.ws-right { margin-left:auto; }
.ws-breadcrumb { font-size:13px; color:var(--muted); margin:0 0 16px; }
.ws-breadcrumb span { color:#9aa8be; }
.ws-banner { display:flex; align-items:center; justify-content:space-between; gap:20px; padding:26px 30px; border-radius:20px; border:1px solid #dfe5ff; background:radial-gradient(circle at 85% 180%,#d1d9ff 0 24%,transparent 24.2% 29%,#ffffff66 29.2% 29.4%,transparent 29.6%),linear-gradient(115deg,#f0f3ff,#e6ebff); }
.ws-kicker { color:#4355c9; font-size:13px; font-weight:600; }
.ws-progress { flex:none; gap:16px; background:#ffffffc9; padding:14px 22px 14px 16px; border-radius:16px; }
.ws-progress p { margin-top:3px; font-size:13px; }
.ws-ring, .ws-ring strong { display:grid; place-items:center; border-radius:50%; }
.ws-ring { width:68px; height:68px; background:conic-gradient(var(--accent) var(--pct),#e3e7fb 0); }
.ws-ring strong { font-size:16px; color:#3446c0; width:55px; height:55px; background:white; }
.ws-tools { margin:30px 0 14px; gap:16px; }
.ws-tools label { display:flex; align-items:center; gap:5px; font-size:13px; color:var(--muted); cursor:pointer; }
.ws-tools input { accent-color:var(--accent); }
.ws-board, .ws-bottom { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:16px; }
.ws-lane { background:#edf1f8; padding:15px; border-radius:16px; }
.ws-lane h3 { padding:2px 3px 13px; }
.ws-lane h3::before { content:""; border:3px solid var(--lane); width:7px; height:7px; border-radius:50%; }
.ws-lane h3 small { font-weight:600; background:#fff; padding:1px 8px; border-radius:10px; }
.ws-empty { color:var(--lane); text-align:center; font-size:13px; border:1px dashed #cfd7e7; border-radius:12px; padding:23px 10px; min-height:158px; display:grid; place-items:center; align-content:center; gap:6px; }
.ws-task, .ws-box { padding:16px; border:1px solid var(--rule); border-radius:13px; box-shadow:0 3px 10px #102f6306; background:#fff; }
.ws-task + .ws-task { margin-top:10px; }
.ws-lines { white-space:pre-wrap; margin-top:6px; font-size:13px; }
.ws-meta { margin:14px 0 0; gap:7px; font-size:13px; }
.ws-avatar { display:grid; place-items:center; color:#455bd9; font-weight:700; background:#e9eeff; border-radius:50%; width:26px; height:26px; }
.ws .ws-alert { color:#b64038; font-size:13px; }
.ws-task p.ws-alert { margin-top:8px; }
.ws-bottom { grid-template-columns:minmax(0,2fr) minmax(0,1fr); margin-top:22px; align-items:start; }
.ws-box { padding:22px; border-radius:16px; }
.ws-box h2 { font-size:18px; }
.ws-message { margin-top:16px; align-items:end; }
.ws-message textarea { flex:1 1 200px; }
.ws-feed { margin-top:16px; overflow-y:auto; max-height:430px; }
.ws-feed article, .ws-member { padding:14px 0; border-top:1px solid var(--rule); }
.ws-member:first-of-type { margin-top:16px; }
.ws-member .ws-avatar { width:36px; height:36px; flex:none; }
.ws-member p, .ws-member .ws-right { font-size:12px; color:var(--muted); }
.ws-member a { font-weight:600; }
.ws dialog { margin:auto; width:min(92%,460px); border:0; border-radius:18px; padding:24px; color:var(--ink); }
.ws dialog::backdrop { background:#111c4255; backdrop-filter:blur(3px); }
.ws dialog form, .ws dialog label { display:grid; gap:16px; min-width:0; }
.ws dialog label { font-size:13px; font-weight:600; gap:6px; flex:1 1 130px; }
.ws input:not([type=checkbox]), .ws textarea, .ws select { font:inherit; color:var(--ink); border:1px solid #d4ddeb; border-radius:9px; padding:9px 10px; font-weight:400; width:100%; min-width:0; resize:vertical; background:#fff; }
.ws .ws-task select { font-size:13px; padding:6px 9px; margin-top:12px; background:#f7f9fc; cursor:pointer; }
.ws :focus-visible { outline:2px solid #6878ed; outline-offset:2px; }
@media (max-width:860px) {
  .ws-board, .ws-bottom { grid-template-columns:1fr; }
  .ws-empty { min-height:80px; padding:12px; }
  .ws-empty svg { display:none; }
  .ws-banner { padding:20px; align-items:flex-start; flex-direction:column; gap:14px; }
  .ws-progress { width:100%; padding:10px; }
  .ws-ring { width:56px; height:56px; }
  .ws-ring strong { width:45px; height:45px; font-size:14px; }
  .ws-box { padding:16px; }
  .ws-tools { gap:8px; }
  .ws-tools h2 { font-size:17px; }
  .ws .ws-primary { padding:9px 12px; }
}
</style>
