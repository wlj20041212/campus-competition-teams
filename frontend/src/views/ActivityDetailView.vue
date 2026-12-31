<script setup>
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { api } from "../api.js";
import { banners, coverForCategory, slotLabel, statusLabels, teamStatus } from "../catalog.js";
import { currentUser } from "../session.js";
import TeamAnalysis from "../components/TeamAnalysis.vue";

const props = defineProps({ id: { type: String, required: true } });
const route = useRoute();
const detail = ref(null);
const loading = ref(true);
const error = ref("");
const notice = ref("");
const busy = ref(false);
const message = ref("");
const matches = ref(null);
const roleSelections = ref({});
let requestVersion = 0;

const team = computed(() => detail.value?.team);
const event = computed(() => banners.find(item => item.title === team.value?.competition));
const isOwner = computed(() => currentUser.value?.username === team.value?.owner);
const canManage = computed(() => isOwner.value && team.value && !team.value.closed && !team.value.hidden);
const myStatus = computed(() => detail.value?.myApplication?.status);
const canReapply = computed(() => team.value && teamStatus(team.value) === "招募中"
  && ["WITHDRAWN", "LEFT"].includes(myStatus.value));
const pending = computed(() => detail.value?.reviewQueue.filter(candidate => candidate.status === "PENDING") || []);
const reviewed = computed(() => detail.value?.reviewQueue.filter(candidate => candidate.status !== "PENDING") || []);
const commonSlots = computed(() => detail.value?.commonSlots || []);
const suitableRoles = computed(() => currentUser.value ? eligibleRoles(currentUser.value) : []);
function eligibleRoles(candidate) {
  const skills = candidate.skills.map(skill => skill.toLowerCase());
  return team.value.roles.filter(role => role.filled < role.seats && role.skills.every(skill => skills.includes(skill.toLowerCase())));
}
function roleName(roleId) {
  return team.value.roles.find(role => role.id === roleId)?.name;
}

async function load(id) {
  const version = ++requestVersion;
  loading.value = true;
  error.value = "";
  try {
    const nextDetail = await api("/teams/" + id);
    if (version === requestVersion) detail.value = nextDetail;
  } catch (problem) {
    if (version === requestVersion) error.value = problem.message;
  } finally {
    if (version === requestVersion) loading.value = false;
  }
}
watch(() => props.id, id => {
  detail.value = null;
  message.value = "";
  matches.value = null;
  notice.value = "";
  roleSelections.value = {};
  load(id);
}, { immediate: true });

async function run(action) {
  const id = props.id;
  busy.value = true;
  error.value = "";
  notice.value = "";
  try {
    await action(id);
  } catch (problem) {
    if (props.id === id) error.value = problem.message;
  } finally {
    busy.value = false;
  }
}
function apply() {
  return run(async id => {
    await api("/teams/" + id + "/applications", { method: "POST", data: { message: message.value } });
    if (props.id === id) {
      await load(id);
      notice.value = "申请已提交";
    }
  });
}
function recommend() {
  return run(async id => {
    const result = await api("/teams/" + id + "/match");
    if (props.id !== id) return;
    matches.value = result;
    for (const assignment of result.assignments) roleSelections.value[assignment.applicationId] = assignment.roleId;
  });
}
function approvePlan() {
  const proposal = matches.value;
  if (!window.confirm("确认按推荐岗位录取这 " + proposal.assignments.length + " 名同学？")) return;
  return run(async id => {
    try {
      await api("/teams/" + id + "/match/approve", { method: "POST", data: proposal });
    } finally {
      if (props.id === id) {
        matches.value = null;
        await load(id);
      }
    }
    if (props.id === id) notice.value = "已按推荐阵容录取 " + proposal.assignments.length + " 名同学";
  });
}
function review(candidate, action) {
  return run(async id => {
    await api("/teams/" + id + "/applications/" + candidate.id, {
      method: "POST", data: { action, roleId: action === "APPROVE" ? roleSelections.value[candidate.id] : null }
    });
    if (props.id === id) {
      matches.value = null;
      await load(id);
      notice.value = action === "APPROVE" ? "已录取该申请人" : "已拒绝该申请";
    }
  });
}
function cancelApplication(leaving) {
  const prompt = leaving ? "确认退出队伍？退出后将释放已占用的岗位。" : "确认撤回本次申请？";
  if (!window.confirm(prompt)) return;
  return run(async id => {
    await api("/teams/" + id + "/applications/me/" + (leaving ? "leave" : "withdraw"), { method: "POST", data: {} });
    if (props.id === id) {
      await load(id);
      notice.value = leaving ? "已退出队伍" : "申请已撤回";
    }
  });
}
function closeRecruitment() {
  if (!window.confirm("确认关闭招募？已录取成员会保留，待审核申请将结束。")) return;
  return run(async id => {
    await api("/teams/" + id + "/close", { method: "POST", data: {} });
    if (props.id === id) {
      matches.value = null;
      await load(id);
      notice.value = "招募已关闭";
    }
  });
}
</script>

<template>
  <main class="activity-page-container competition-detail">
    <div class="back-arrow-container">
      <RouterLink class="back-arrow" to="/#plaza" aria-label="返回招募广场"><i class="fas fa-arrow-left" aria-hidden="true"></i></RouterLink>
    </div>
    <p v-if="loading && !team" class="notice" role="status">正在加载招募…</p>
    <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
    <p v-if="notice" class="notice notice-success" role="status">{{ notice }}</p>
    <div v-if="team" class="activity-page-wrapper">
      <div class="activity-main-content">
        <section class="activity-title-section">
          <h1>{{ team.title }}</h1>
          <div class="activity-tags">
            <span class="tag tag-green">{{ team.category }}</span><span class="tag tag-blue">{{ teamStatus(team) }}</span>
          </div>
        </section>
        <section class="activity-author-section">
          <div class="author-info">
            <div class="author-avatar avatar-letter" aria-hidden="true">{{ team.ownerName.charAt(0) }}</div>
            <div class="author-details">
              <RouterLink class="author-name" :to="{ name: 'profile', params: { username: team.owner } }">{{ team.ownerName }}</RouterLink>
              <span class="author-rating">{{ team.competition }}</span>
            </div>
          </div>
          <div class="signup-deadline">
            <i class="far fa-clock" aria-hidden="true"></i><span>{{ team.deadline }} 组队截止</span>
          </div>
        </section>
        <img :src="coverForCategory(team.category)" alt="" class="activity-main-image" />
        <section class="activity-card detail-card">
          <h2><i class="fas fa-bullhorn"></i> 招募说明</h2>
          <p class="preserve-lines">{{ team.description }}</p>
          <p v-if="event">
            赛事报名安排请查看 <a :href="event.url" target="_blank" rel="noopener noreferrer">{{ event.source }} ↗</a>
          </p>
        </section>
        <section v-if="detail.roster.length || isOwner" class="activity-card detail-card">
          <h2>队伍成员</h2>
          <p>共同空闲时段 {{ commonSlots.map(slotLabel).join('、') }}</p>
          <div class="role-display">
            <RouterLink :to="{ name: 'profile', params: { username: team.owner } }">{{ team.ownerName }}</RouterLink>
            <span>队长</span>
          </div>
          <div v-for="member in detail.roster" :key="member.username" class="role-display">
            <RouterLink :to="{ name: 'profile', params: { username: member.username } }">{{ member.name }}</RouterLink>
            <span>{{ roleName(member.roleId) }}</span>
          </div>
        </section>
        <section class="activity-card detail-card">
          <h2><i class="fas fa-users"></i> 招募岗位</h2>
          <div v-for="role in team.roles" :key="role.id" class="role-display">
            <div><h3>{{ role.name }}</h3><p>{{ role.skills.join(' · ') }}</p></div>
            <strong>{{ role.filled }} / {{ role.seats }} 人</strong>
          </div>
        </section>
        <TeamAnalysis v-if="isOwner || myStatus === 'APPROVED'" id="team-analysis" :team-id="id" :refresh-key="requestVersion" />
        <template v-if="isOwner">
          <section id="applications" class="activity-card detail-card">
            <div class="row-title">
              <h2><i class="fas fa-clipboard-list"></i> 申请管理</h2>
              <button v-if="canManage" class="action secondary" type="button" :disabled="busy || !pending.length" @click="recommend">生成岗位建议</button>
            </div>
            <p v-if="!pending.length" class="subtle">暂无待处理申请。</p>
            <div v-if="matches" class="match-result">
              <h3>推荐阵容</h3>
              <p>可填补 {{ matches.assignments.length }} / {{ matches.vacancies }} 个空缺，按申请顺序可填补 {{ matches.arrivalOrderCount }} 个。</p>
              <p v-if="matches.slot && matches.assignments.length">共同空闲时段 {{ slotLabel(matches.slot) }}</p>
              <ul v-if="matches.assignments.length">
                <li v-for="assignment in matches.assignments" :key="assignment.applicationId">{{ assignment.name }} · {{ assignment.roleName }}</li>
              </ul>
              <div v-if="matches.assignments.length" class="candidate-actions">
                <button class="action" type="button" :disabled="busy" @click="approvePlan">按推荐阵容录取 {{ matches.assignments.length }} 人</button>
                <RouterLink to="/experiments">查看匹配实验 →</RouterLink>
              </div>
            </div>
            <article v-for="candidate in pending" :key="candidate.id" class="candidate">
              <div class="row-title">
                <RouterLink :to="{ name: 'profile', params: { username: candidate.username } }"><strong>{{ candidate.name }}</strong></RouterLink>
                <span class="tag tag-blue">待审核</span>
              </div>
              <p>{{ candidate.skills.join(' · ') }}</p>
              <p class="subtle">{{ candidate.slots.map(slotLabel).join('、') }}</p>
              <p v-if="candidate.message" class="preserve-lines">{{ candidate.message }}</p>
              <div v-if="canManage" class="candidate-actions">
                <select v-model="roleSelections[candidate.id]" :aria-label="candidate.name + '的岗位'">
                  <option :value="undefined" disabled>选择录取岗位</option>
                  <option v-for="role in eligibleRoles(candidate)" :key="role.id" :value="role.id">{{ role.name }}</option>
                </select>
                <button class="action" type="button" :disabled="busy || !eligibleRoles(candidate).some(role => role.id === roleSelections[candidate.id])"
                  @click="review(candidate, 'APPROVE')">录取 {{ candidate.name }}</button>
                <button class="action secondary" type="button" :disabled="busy" @click="review(candidate, 'REJECT')">拒绝</button>
              </div>
            </article>
          </section>
          <section v-if="reviewed.length" class="activity-card detail-card">
            <h2>审核记录</h2>
            <div v-for="candidate in reviewed" :key="candidate.id" class="role-display">
              <span>{{ candidate.name }}</span><span>{{ statusLabels[candidate.status] }}<template v-if="candidate.roleId"> · {{ roleName(candidate.roleId) }}</template></span>
            </div>
          </section>
        </template>
      </div>
      <aside class="activity-sidebar">
        <section class="sidebar-card action-panel">
        <h2>{{ isOwner || myStatus === 'APPROVED' ? '队伍概况' : '申请加入' }}</h2>
        <a v-if="isOwner || myStatus === 'APPROVED'" class="action secondary workspace-link" href="#team-analysis">✦ AI 分析</a>
        <RouterLink v-if="isOwner || myStatus === 'APPROVED'" class="action workspace-link" :to="{ name: 'workspace', params: { id: team.id } }">进入备赛空间 →</RouterLink>
        <template v-if="isOwner">
          <h3>当前阵容共同空闲</h3>
          <p>{{ commonSlots.map(slotLabel).join('、') || '暂无共同空闲时段' }}</p>
          <p class="subtle">已录取 {{ reviewed.filter(candidate => candidate.status === 'APPROVED').length }} 人</p>
          <a v-if="pending.length" class="action secondary" href="#applications">查看 {{ pending.length }} 份待审核申请</a>
          <div v-if="canManage" class="owner-controls">
            <RouterLink class="action secondary" :to="{ name: 'edit-team', params: { id: team.id } }">编辑招募</RouterLink>
            <button type="button" class="action secondary" :disabled="busy" @click="closeRecruitment">关闭招募</button>
          </div>
        </template>
        <template v-else-if="detail.myApplication && !canReapply">
          <p role="status">{{ statusLabels[detail.myApplication.status] }}</p>
          <p v-if="detail.myApplication.roleId">{{ roleName(detail.myApplication.roleId) }}</p>
          <button v-if="myStatus === 'PENDING' || myStatus === 'APPROVED'" class="action secondary" type="button"
            :disabled="busy" @click="cancelApplication(myStatus === 'APPROVED')">
            {{ myStatus === 'APPROVED' ? '退出队伍' : '撤回申请' }}
          </button>
        </template>
        <p v-else-if="teamStatus(team) !== '招募中'">{{ teamStatus(team) }}</p>
        <RouterLink v-else-if="!currentUser" class="btn-join" :to="{ name: 'auth', query: { next: route.fullPath } }">登录后申请</RouterLink>
        <template v-else-if="!currentUser.skills.length || !currentUser.slots.length">
          <p>申请前请先填写技能和每周空闲时段。</p>
          <RouterLink class="action" :to="{ name: 'edit-profile', query: { next: route.fullPath } }">完善个人资料</RouterLink>
        </template>
        <template v-else-if="!suitableRoles.length">
          <p>现有技能暂时无法满足空缺岗位的要求。</p>
          <RouterLink class="action secondary" :to="{ name: 'edit-profile', query: { next: route.fullPath } }">查看我的技能</RouterLink>
        </template>
        <form v-else class="application-form" @submit.prevent="apply">
          <p>符合技能要求的岗位 {{ suitableRoles.map(role => role.name).join('、') }}</p>
          <label for="application-message">申请说明（选填）</label>
          <textarea id="application-message" v-model="message" rows="4" maxlength="300" placeholder="介绍你擅长的内容或相关经历"></textarea>
          <button class="btn-join" :disabled="busy" type="submit">{{ busy ? '提交中…' : canReapply ? '重新申请' : '提交申请' }}</button>
        </form>
        </section>
      </aside>
    </div>
  </main>
</template>
