<script setup>
import { inject } from "vue";
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api } from "../api.js";
import { banners, categories, categoryIcons, slotLabel, statusLabels, teamStatus, vacancies } from "../catalog.js";
import { currentUser } from "../session.js";

const route = useRoute();
const openAnalysis = inject("openAnalysis");
const router = useRouter();
const teams = ref([]);
const members = ref([]);
const fits = ref({});
const currentSlide = ref(0);
const loading = ref(true);
const error = ref("");
const filter = ref("all");
const sorting = ref("recent");
const saving = ref([]);
let slideInterval;
let loadVersion = 0;

const activeCategory = computed(() => route.query.category || "");
const keyword = computed(() => String(route.query.keyword || "").trim());
const displayTeams = computed(() => {
  const results = teams.value.filter(team => {
    const event = banners.find(item => team.competition.includes(item.title));
    const terms = [team.title, team.competition, event?.keyword || "", team.category, team.ownerName, ...team.roles.flatMap(role => [role.name, ...role.skills])];
    const fit = fits.value[team.id];
    return (!keyword.value || terms.some(term => term.toLowerCase().includes(keyword.value.toLowerCase()))) &&
      (!activeCategory.value || team.category === activeCategory.value) &&
      (filter.value !== "open" || teamStatus(team) === "招募中") &&
      (filter.value !== "fit" || fit?.reason === null) &&
      (filter.value !== "saved" || fit?.saved);
  });
  if (sorting.value === "deadline") results.sort((a, b) => a.deadline.localeCompare(b.deadline));
  return results;
});
const recommended = computed(() => {
  const mySkills = (currentUser.value?.skills || []).map(skill => skill.toLowerCase());
  return members.value.filter(member => member.username !== currentUser.value?.username)
    .map(member => ({ ...member, shared: member.skills.filter(skill => mySkills.includes(skill.toLowerCase())) }))
    .sort((a, b) => b.shared.length - a.shared.length).slice(0, 6);
});
const filters = computed(() => [
  ["all", "全部"], ["open", "招募中"],
  ...(currentUser.value ? [["fit", "我能申请"], ["saved", "我的收藏"]] : [])
]);
function goToSlide(index) {
  currentSlide.value = (index + banners.length) % banners.length;
}
function stopSlideShow() {
  clearInterval(slideInterval);
}
function startSlideShow() {
  stopSlideShow();
  if (!window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    slideInterval = setInterval(() => goToSlide(currentSlide.value + 1), 8000);
  }
}
function filterCategory(category) {
  router.push({ name: "home", query: { ...route.query, category: category || undefined }, hash: "#plaza" });
}
function clearFilters() {
  filter.value = "all";
  router.push({ name: "home", hash: "#plaza" });
}
async function load() {
  const version = ++loadVersion;
  loading.value = true;
  error.value = "";
  fits.value = {};
  try {
    const [list, people, eligibility] = await Promise.all([
      api("/teams"), api("/members"), currentUser.value ? api("/discovery") : []
    ]);
    if (version !== loadVersion) return;
    teams.value = list;
    members.value = people;
    fits.value = Object.fromEntries(eligibility.map(item => [item.teamId, item]));
  } catch (problem) {
    if (version === loadVersion) error.value = problem.message;
  } finally {
    if (version === loadVersion) loading.value = false;
  }
}
async function toggleFavorite(id) {
  if (!currentUser.value) {
    router.push({ name: "auth", query: { next: route.fullPath } });
    return;
  }
  const fit = fits.value[id];
  if (!fit || saving.value.includes(id)) return;
  saving.value.push(id);
  try {
    await api("/teams/" + id + "/favorite", { method: "PUT", data: { saved: !fit.saved } });
    fit.saved = !fit.saved;
  } catch (problem) {
    error.value = problem.message;
  } finally {
    saving.value = saving.value.filter(item => item !== id);
  }
}
function fitLabel(team) {
  const fit = fits.value[team.id];
  if (!fit) return "";
  if (fit.reason) return fit.status && !["LEFT", "WITHDRAWN"].includes(fit.status) ? statusLabels[fit.status] : fit.reason;
  const roles = team.roles.filter(role => fit.eligibleRoles.includes(role.id)).map(role => role.name);
  return "可申请 " + roles.join("、") + " · " + slotLabel(fit.commonSlots[0]) + (fit.commonSlots.length > 1 ? "等" : "");
}
watch(() => currentUser.value?.username, () => { filter.value = "all"; load(); });
onMounted(() => { startSlideShow(); load(); });
onUnmounted(stopSlideShow);
</script>

<template>
  <main class="main-content competition-home">
    <section class="activities-section" aria-label="赛事推荐">
      <div class="carousel-container" @mouseenter="stopSlideShow" @mouseleave="startSlideShow" @focusin="stopSlideShow" @focusout="startSlideShow">
        <div v-for="(slide, i) in banners" :key="slide.title" class="carousel-slide"
          :class="[slide.theme, { active: currentSlide === i }]" :aria-hidden="currentSlide !== i"
          :style="{ backgroundImage: 'linear-gradient(90deg, #111e3bf5 0%, #1c2b50de 28%, #15224080 49%, #263b5700 68%), url(' + slide.photo + ')' }">
          <div class="slide-content">
            <span class="hero-label">{{ slide.category }} · {{ slide.keyword }}</span>
            <h1 :class="{ 'long-title': slide.title.length > 14 }">{{ slide.title }}</h1>
            <p>{{ slide.description }}</p>
            <div class="hero-actions">
              <RouterLink class="btn" :tabindex="currentSlide === i ? 0 : -1"
                :to="{ name: 'home', query: { keyword: slide.keyword }, hash: '#plaza' }"
                @click="filter = 'open'">查看招募 →</RouterLink>
              <button type="button" class="btn hero-analyze" :tabindex="currentSlide === i ? 0 : -1" @click="openAnalysis()">✦ AI 分析</button>
            </div>
          </div>
        </div>
        <div class="carousel-indicators">
          <button v-for="(slide, i) in banners" :key="slide.title" type="button" class="indicator"
            :class="{ active: currentSlide === i }" :aria-label="slide.title" :aria-pressed="currentSlide === i" @click="goToSlide(i)" />
        </div>
        <button type="button" class="carousel-control prev" aria-label="上一张" @click="goToSlide(currentSlide - 1)"><i class="fas fa-chevron-left"></i></button>
        <button type="button" class="carousel-control next" aria-label="下一张" @click="goToSlide(currentSlide + 1)"><i class="fas fa-chevron-right"></i></button>
      </div>
    </section>
    <section class="event-directory" aria-label="赛事目录">
      <article v-for="event in banners" :key="event.title">
        <h2>{{ event.title }}</h2>
        <div class="event-links">
          <a :href="event.url" target="_blank" rel="noopener noreferrer">{{ event.source }} ↗</a>
          <RouterLink :to="{ name: 'create', query: { event: event.keyword } }">发布招募 →</RouterLink>
        </div>
      </article>
    </section>
    <section id="plaza" class="plaza">
      <div class="plaza-heading">
        <h2>招募广场 <small>{{ displayTeams.length }} 支队伍</small></h2>
        <select v-model="sorting" aria-label="招募排序"><option value="recent">最新发布</option><option value="deadline">即将截止</option></select>
      </div>
      <div class="plaza-filters">
        <div class="tag-bar__container">
          <button v-for="category in ['', ...categories]" :key="category" type="button" class="tag-bar__tag"
            :class="{ 'selected-tag': category === activeCategory }" :aria-pressed="category === activeCategory"
            @click="filterCategory(category)">{{ category || '全部类别' }}</button>
        </div>
        <div class="filter-options">
          <button v-for="[value, label] in filters" :key="value" type="button" :aria-pressed="filter === value" @click="filter = value">{{ label }}</button>
        </div>
      </div>
      <button v-if="keyword" type="button" class="search-chip" @click="clearFilters">搜索「{{ keyword }}」 ×</button>
      <p v-if="loading" class="notice" role="status">正在加载招募…</p>
      <p v-else-if="error" class="notice notice-error" role="alert">{{ error }} <button type="button" class="text-button" @click="load">重试</button></p>
      <div v-else-if="!displayTeams.length" class="empty-plaza">
        <p>{{ filter === 'saved' ? '这里还没有收藏的队伍。' : '没有符合当前条件的招募。' }}</p>
        <RouterLink v-if="filter === 'fit' && (!currentUser.skills.length || !currentUser.slots.length)" to="/profile/edit" class="action">完善个人资料</RouterLink>
        <RouterLink v-if="banners.some(item => item.keyword === keyword)" class="action"
          :to="{ name: 'create', query: { event: keyword } }">为此赛事发布招募</RouterLink>
        <button type="button" class="text-button" @click="clearFilters">查看全部招募</button>
      </div>
      <div v-else class="team-grid">
        <article v-for="team in displayTeams" :key="team.id" class="team-tile" :data-category="team.category">
          <div class="tile-top">
            <span class="tile-category"><i :class="categoryIcons[team.category] || 'fas fa-trophy'"></i>{{ team.category }}</span>
            <button type="button" class="save-team" :aria-label="(fits[team.id]?.saved ? '取消收藏 ' : '收藏 ') + team.title"
              :title="fits[team.id]?.saved ? '取消收藏' : '收藏'" :aria-pressed="!!fits[team.id]?.saved"
              :disabled="saving.includes(team.id)" @click="toggleFavorite(team.id)">{{ fits[team.id]?.saved ? '★' : '☆' }}</button>
          </div>
          <h3><RouterLink :to="{ name: 'detail', params: { id: team.id } }">{{ team.title }}</RouterLink></h3>
          <p class="tile-event">{{ team.competition }}</p>
          <div class="tile-roles">
            <span v-for="role in team.roles" :key="role.id" :class="{ filled: role.filled === role.seats }">{{ role.name }} · {{ role.seats - role.filled }} 人</span>
          </div>
          <p v-if="fits[team.id]" class="fit-note" :class="{ suitable: !fits[team.id].reason }">{{ fitLabel(team) }}</p>
          <div class="tile-footer">
            <span class="tile-author"><b>{{ team.ownerName.charAt(0) }}</b>{{ team.ownerName }}</span>
            <span>{{ team.deadline.slice(5).replace('-', '/') }} 截止</span>
            <strong :class="{ open: teamStatus(team) === '招募中' }">{{ teamStatus(team) === '招募中' ? '缺 ' + vacancies(team) + ' 人' : teamStatus(team) }}</strong>
          </div>
        </article>
      </div>
    </section>
    <section v-if="recommended.length" class="teammates">
      <h2>推荐队友</h2>
      <div class="team-grid">
        <RouterLink v-for="member in recommended" :key="member.username" class="person-tile"
          :to="{ name: 'profile', params: { username: member.username } }">
          <span class="avatar">{{ member.name.charAt(0) }}</span>
          <div><h3>{{ member.name }} <small>{{ member.shared.length ? '共同技能 ' + member.shared.length + ' 项' : member.major }}</small></h3>
            <p>{{ member.skills.join(' · ') }}</p></div>
          <span aria-hidden="true">→</span>
        </RouterLink>
      </div>
    </section>
  </main>
</template>

<style scoped>
.hero-actions { display: flex; gap: 12px; }
.slide-content .long-title { max-width: 17em; font-size: clamp(24px, 2.6vw, 34px); }
.event-directory { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; margin: 20px 0; }
.event-directory article { display: grid; align-content: space-between; gap: 16px; background: white; border: 1px solid #e4e9f4; border-radius: 16px; padding: 18px 20px; }
.event-directory h2 { font-size: 17px; line-height: 1.55; color: #192541; }
.event-links { display: flex; justify-content: space-between; gap: 12px; font-size: 14px; }
.event-links a { color: #3546c6; }
.event-links a:hover { text-decoration: underline; }
@media (max-width: 850px) {
  .event-directory { grid-template-columns: 1fr; gap: 10px; }
  .event-directory article { gap: 8px; padding: 14px 16px; }
}
.competition-home .activities-section .hero-analyze { border: 1px solid #ffffff99; color: white; background: #16234255; }
.competition-home .activities-section .hero-analyze:hover { background: #162342a0; }
@media (max-width: 650px) {
  .slide-content .long-title { font-size: 21px; }
  .competition-home .activities-section .hero-actions .btn { padding: 10px 14px; font-size: 14px; }
}
</style>
