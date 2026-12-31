<script setup>
import { computed, reactive, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import AvailabilityPicker from "../components/AvailabilityPicker.vue";
import { banners, categories, parseSkills, today } from "../catalog.js";
import { api } from "../api.js";
import { currentUser } from "../session.js";

const router = useRouter();
const route = useRoute();
let roleKey = 0;
const newRole = () => ({ key: ++roleKey, name: "", skills: "", seats: 1 });
const blankForm = () => {
  const event = banners.find(item => item.keyword === route.query.event);
  return {
    title: "", competition: event?.title || "", category: event?.category || "", deadline: "", description: "",
    slots: [...currentUser.value.slots], roles: [newRole()]
  };
};
function chooseEvent(event) {
  form.competition = event.title;
  form.category = event.category;
}
const form = reactive(blankForm());
const editing = computed(() => route.name === "edit-team");
const editable = ref(false);
const loading = ref(false);
const busy = ref(false);
const error = ref("");

watch(() => route.params.id, async (id, previous, onCleanup) => {
  let active = true;
  onCleanup(() => { active = false; });
  error.value = "";
  editable.value = !id;
  loading.value = Boolean(id);
  if (!id) {
    Object.assign(form, blankForm());
    return;
  }
  try {
    const { team } = await api("/teams/" + id);
    if (!active) return;
    if (team.owner !== currentUser.value?.username || team.closed || team.hidden) {
      error.value = "当前招募无法编辑。";
      return;
    }
    Object.assign(form, {
      title: team.title, competition: team.competition, category: team.category,
      deadline: team.deadline, description: team.description, slots: team.slots,
      roles: team.roles.map(role => ({
        key: ++roleKey, id: role.id, name: role.name, skills: role.skills.join("，"), seats: role.seats, filled: role.filled
      }))
    });
    editable.value = true;
  } catch (problem) {
    if (active) error.value = problem.message;
  } finally {
    if (active) loading.value = false;
  }
}, { immediate: true });

async function submit() {
  error.value = "";
  busy.value = true;
  try {
    const data = { ...form, roles: form.roles.map(role => ({
      id: role.id, name: role.name, skills: parseSkills(role.skills), seats: role.seats
    })) };
    const team = editing.value
      ? await api("/teams/" + route.params.id, { method: "PUT", data })
      : await api("/teams", { method: "POST", data });
    await router.push({ name: "detail", params: { id: team.id } });
  } catch (problem) {
    error.value = problem.message;
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <div class="profile-page-wrapper">
    <div class="back-arrow-container">
      <RouterLink :to="editing ? { name: 'detail', params: { id: route.params.id } } : '/'" class="back-arrow" aria-label="返回">
        <i class="fas fa-arrow-left"></i>
      </RouterLink>
    </div>
    <main class="activity-create-page">
      <div class="activity-create-header">
        <h2><i :class="editing ? 'fas fa-edit' : 'fas fa-plus-circle'"></i> {{ editing ? '编辑竞赛招募' : '发布竞赛招募' }}</h2>
      </div>
      <p v-if="loading" class="notice" role="status">正在加载招募…</p>
      <p v-else-if="!editable && error" class="notice notice-error" role="alert">{{ error }}</p>
      <form v-else-if="editable" @submit.prevent="submit">
        <section class="form-section">
          <h3><i class="fas fa-info-circle"></i> 基本信息</h3>
          <div class="form-group">
            <label for="team-title">招募标题</label>
            <input id="team-title" v-model="form.title" required maxlength="80" placeholder="例如：数学建模组招募 Python 编程队友" />
          </div>
          <div class="form-group">
            <label for="competition-name">赛事名称</label>
            <input id="competition-name" v-model="form.competition" required maxlength="80" placeholder="选择常用赛事或输入其他赛事名称" />
            <div class="event-options">
              <button v-for="event in banners" :key="event.title" type="button"
                :aria-pressed="form.competition === event.title" @click="chooseEvent(event)">{{ event.keyword }}</button>
            </div>
          </div>
          <div class="form-row">
            <div class="form-group">
              <label for="category">赛事类别</label>
              <select id="category" v-model="form.category" required>
                <option disabled value="">请选择类别</option>
                <option v-for="category in categories" :key="category">{{ category }}</option>
              </select>
            </div>
            <div class="form-group">
              <label for="deadline">申请截止日期</label>
              <input id="deadline" v-model="form.deadline" type="date" :min="today()" required />
            </div>
          </div>
          <div class="form-group">
            <label for="description">招募说明</label>
            <textarea id="description" v-model="form.description" required maxlength="1200"
              placeholder="介绍参赛方向、已有分工和本轮招募目标"></textarea>
          </div>
        </section>

        <section class="form-section">
          <h3><i class="fas fa-users"></i> 招募岗位</h3>
          <div v-for="(role, index) in form.roles" :key="role.key" class="role-fields">
            <div class="row-title"><strong>岗位 {{ index + 1 }}<span v-if="role.filled"> · 已录取 {{ role.filled }} 人</span></strong>
              <button v-if="form.roles.length > 1 && !role.filled" class="text-button" type="button" @click="form.roles.splice(index, 1)">移除</button>
            </div>
            <div class="form-row">
              <div class="form-group">
                <label :for="'role-' + role.key">岗位名称</label>
                <input :id="'role-' + role.key" v-model="role.name" required maxlength="32" placeholder="例如：前端开发" />
              </div>
              <div class="form-group">
                <label :for="'seats-' + role.key">招募人数</label>
                <input :id="'seats-' + role.key" v-model.number="role.seats" type="number" :min="role.filled || 1" max="5" required />
              </div>
            </div>
            <div class="form-group">
              <label :for="'skills-' + role.key">必备技能</label>
              <input :id="'skills-' + role.key" v-model="role.skills" required maxlength="320" placeholder="例如：Vue，TypeScript" />
            </div>
          </div>
          <button type="button" class="action secondary" :disabled="form.roles.length >= 6" @click="form.roles.push(newRole())">添加岗位</button>
        </section>

        <section class="form-section">
          <h3><i class="far fa-clock"></i> 队长的每周空闲时段</h3>
          <AvailabilityPicker v-model="form.slots" />
        </section>
        <p v-if="error" class="notice notice-error" role="alert">{{ error }}</p>
        <button type="submit" class="action" :disabled="busy">{{ busy ? '保存中…' : editing ? '保存修改' : '发布招募' }}</button>
      </form>
    </main>
  </div>
</template>
<style scoped>
.activity-create-page {
  max-width: 900px;
  margin: 40px auto;
  padding: 30px;
  background: var(--card-bg-color);
  border-radius: 15px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.05);
}

.activity-create-header {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  margin-bottom: 30px;
  padding-bottom: 20px;
  border-bottom: 2px solid var(--border-color);
}

.activity-create-header h2 {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 28px;
  color: var(--text-dark);
}

.header-subtitle {
  margin-top: 8px;
  font-size: 14px;
  color: var(--text-light);
}

.form-section h3 {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 18px;
  color: var(--text-dark);
  margin-bottom: 20px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--border-color);
}

.required {
  color: #e74c3c;
  font-weight: bold;
}

.form-section {
  margin-bottom: 35px;
  background: #fafafa;
  padding: 25px;
  border-radius: 12px;
  border: 1px solid var(--border-color);
}

.form-group {
  margin-bottom: 22px;
}

.form-group label {
  display: block;
  margin-bottom: 8px;
  font-weight: 500;
  color: var(--text-dark);
  font-size: 14px;
}

.form-group input,
.form-group select,
.form-group textarea {
  width: 100%;
  padding: 13px 16px;
  border: 2px solid var(--border-color);
  border-radius: 10px;
  font-size: 15px;
  transition: all 0.3s ease;
  background: white;
}

.form-group input:focus,
.form-group select:focus,
.form-group textarea:focus {
  outline: none;
  border-color: var(--primary-green);
  box-shadow: 0 0 0 3px rgba(84, 150, 136, 0.1);
}

.form-row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.event-options { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 10px; }
.event-options button { border: 1px solid #dfe5f5; color: #3546c6; background: white; border-radius: 18px; padding: 6px 12px; font-size: 14px; }
.event-options button:hover, .event-options button[aria-pressed="true"] { background: #e6ebff; border-color: #9da9ee; }
@media (max-width: 600px) {
  .activity-create-page { margin: 20px auto; padding: 16px; }
  .activity-create-header h2 { font-size: 22px; }
  .form-section { padding: 14px; }
  .form-row { grid-template-columns: 1fr; gap: 0; }
}
</style>
