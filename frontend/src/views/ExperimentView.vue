<script setup>
import { computed, onMounted, reactive, ref, shallowRef } from "vue";
import { api } from "../api.js";
import { slotLabel } from "../catalog.js";
import TeamAnalysis from "../components/TeamAnalysis.vue";

const defaults = { applicants: 12, samples: 60, seed: 231224 };
const form = reactive({ ...defaults });
const report = shallowRef(null);
const loading = ref(false);
const error = ref("");
const selected = ref(1);
const onlyImproved = ref(false);
const strategies = [
  { key: "arrival", name: "顺序贪心" },
  { key: "augmenting", name: "增广路匹配" }
];
const changed = computed(() => report.value && Object.keys(defaults).some(k => form[k] !== report.value.config[k]));
const gain = sample => sample.augmenting.assignments.length - sample.arrival.assignments.length;
const visibleSamples = computed(() => onlyImproved.value ? report.value.samples.filter(s => gain(s) > 0) : report.value.samples);
const sample = computed(() => report.value.samples[selected.value - 1]);
const percent = (n, d) => (100 * n / d).toFixed(1) + "%";
const metrics = computed(() => {
  const { config, vacancies, arrival, augmenting } = report.value;
  return [
    { label: "岗位填补率", field: "filled", total: config.samples * vacancies },
    { label: "满编比例", field: "fullTeams", total: config.samples },
    { label: "单组耗时中位数", field: "medianNanos", total: Math.max(arrival.medianNanos, augmenting.medianNanos, 1) }
  ];
});

async function run() {
  if (loading.value) return;
  loading.value = true;
  error.value = "";
  try {
    const data = await api("/experiments/run", { method: "POST", data: form });
    selected.value = data.samples.find(s => gain(s) > 0)?.id || 1;
    onlyImproved.value = false;
    report.value = data;
  } catch (e) {
    error.value = e.message || "实验未完成，请重试";
  } finally {
    loading.value = false;
  }
}
function filterSamples() {
  if (!visibleSamples.value.some(s => s.id === selected.value)) selected.value = visibleSamples.value[0].id;
}
function assigned(outcome, id) {
  return outcome.assignments.find(a => a.applicationId === id)?.roleName || "未分配";
}
function occupant(outcome, roleId, seat) {
  return outcome.assignments.filter(a => a.roleId === roleId)[seat - 1]?.name;
}
function exportCsv() {
  const { config, samples, roles, slots, vacancies } = report.value;
  const rows = [[
    "数据来源", "随机种子", "报名人数", "模拟组数", "组号", "岗位顺序及名额", "可选时段", "总名额",
    ...strategies.flatMap(s => ["共同时间", "填补数", "是否满编", "耗时(ns)", "岗位分配"].map(label => s.name + label)),
    ...samples[0].candidates.map(c => "P" + c.id + " 技能及空闲时段")
  ]];
  for (const s of samples) {
    rows.push([
      "模拟", config.seed, config.applicants, config.samples, s.id,
      roles.map(r => r.name + "(" + r.skills.join("+") + ")×" + r.seats).join(" / "), slots.map(slotLabel).join(" / "), vacancies,
      ...strategies.flatMap(({ key }) => {
        const { slot, assignments, nanos } = s[key];
        return [slotLabel(slot), assignments.length, assignments.length === vacancies ? 1 : 0, nanos,
          assignments.map(a => a.name + "→" + a.roleName).join(" / ")];
      }),
      ...s.candidates.map(c => c.skills.join("+") + " | " + c.slots.map(slotLabel).join(" / "))
    ]);
  }
  const csv = rows.map(row => row.map(v => '"' + String(v).replaceAll('"', '""') + '"').join(",")).join("\r\n");
  const url = URL.createObjectURL(new Blob(["\uFEFF", csv], { type: "text/csv;charset=utf-8;" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `岗位匹配模拟_${config.seed}_${config.applicants}人_${config.samples}组.csv`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
onMounted(run);
</script>

<template>
  <main class="match-lab">
    <header class="lab-heading">
      <div>
        <h1>岗位匹配实验 <span>模拟数据</span></h1>
        <p>顺序贪心按报名先后分配岗位，增广路匹配会尝试调换岗位，给后来者腾出名额。</p>
        <p>导出 CSV 可用 Excel 逐组核对模拟名单、岗位分配和耗时，方便复现实验。</p>
      </div>
      <button class="lab-btn export" type="button" :disabled="loading || !report" @click="exportCsv">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3v12m-5-5 5 5 5-5M4 15v4a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-4"/></svg>
        导出实验明细（CSV）
      </button>
    </header>

    <form class="lab-sheet setup" @submit.prevent="run">
      <label>每组报名人数 <small>1–30</small>
        <input type="number" v-model.number="form.applicants" min="1" max="30" required :disabled="loading" />
      </label>
      <label>模拟组数 <small>1–100</small>
        <input type="number" v-model.number="form.samples" min="1" max="100" required :disabled="loading" />
      </label>
      <label>随机种子 <small>最多 9 位</small>
        <input type="number" v-model.number="form.seed" min="0" max="999999999" required :disabled="loading" />
      </label>
      <button class="lab-btn primary" type="submit" :disabled="loading">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 4v16l13-8z" fill="currentColor"/></svg>
        {{ loading ? "运行中…" : "运行实验" }}
      </button>
      <button type="button" class="reset" :disabled="loading" @click="Object.assign(form, defaults); run()">恢复默认</button>
    </form>
    <p v-if="error" role="alert" class="lab-error">{{ error }}</p>

    <template v-if="report">
      <section class="lab-sheet results" aria-live="polite">
        <div class="lab-row">
          <h2>实验结果</h2>
          <div class="report-params">每组 {{ report.config.applicants }} 人 · 共 {{ report.config.samples }} 组 · 种子 {{ report.config.seed }}</div>
        </div>
        <p v-if="changed" class="pending">参数已修改。运行实验后，图表和导出数据会一起更新。</p>
        <div class="metrics">
          <div v-for="metric in metrics" :key="metric.field" class="metric">
            <h3>{{ metric.label }}</h3>
            <div v-for="s in strategies" :key="s.key" :class="['value', s.key]">
              <div class="lab-row">
                <span>{{ s.name }}</span>
                <small v-if="metric.field !== 'medianNanos'">{{ report[s.key][metric.field] }} / {{ metric.total }}</small>
                <strong>{{ metric.field === 'medianNanos' ? (report[s.key][metric.field] / 1000).toFixed(2) + " μs" : percent(report[s.key][metric.field], metric.total) }}</strong>
              </div>
              <div class="track"><div :style="{width: percent(report[s.key][metric.field], metric.total)}"></div></div>
            </div>
          </div>
        </div>
        <div class="findings">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 19h18M5 15l6-6 4 4 6-7m-6 0h6v6"/></svg>
          <span v-if="report.improved">增广路匹配在 <b>{{ report.improved }}</b> 组中多填了 <b>{{ report.augmenting.filled - report.arrival.filled }}</b> 个名额，满编队伍增加 <b>{{ report.augmenting.fullTeams - report.arrival.fullTeams }}</b> 支。</span>
          <span v-else>本次两种方法在各组填补的名额数相同，具体的岗位分配可能不同。</span>
        </div>
        <details>
          <summary>实验条件与计算方法</summary>
          <p>每队招募 {{ report.vacancies }} 人，岗位按
            {{ report.roles.map(r => r.skills[0] + " × " + r.seats).join("、") }} 排列。两种方法分别尝试{{ report.slots.map(slotLabel).join("、") }}，选取填补人数最多的时段，并列时取第一个。</p>
          <p>候选人按报名顺序编号。顺序贪心选取第一个符合技能的空缺。增广路匹配还会尝试把已安排的人调至其他合适岗位，为后来者腾出名额。每人至多担任一个岗位。</p>
          <p>Java Random 按种子生成名单。每项技能独立抽取，Figma 概率为 18%，其他技能各为 35%。三个时段各以 55% 概率可用。技能或时段为空时单独重抽该项，直至非空。模拟不读取真实报名数据。</p>
          <p>岗位填补率为已分配人数除以总名额。满编比例为填满全部岗位的组数除以模拟组数。两种方法各预热 10 次，逐组交替先后次序计时。耗时仅统计匹配计算，条形以两者较大值为满幅，实际时间受运行环境影响。</p>
        </details>
      </section>

      <TeamAnalysis :experiment="report.config" />
      <section class="lab-sheet inspection">
        <div class="lab-row">
          <h2>逐组查看</h2>
          <div class="choose">
            <label><input type="checkbox" v-model="onlyImproved" :disabled="!report.improved" @change="filterSamples"/> 只看填补数增加的组</label>
            <select v-model.number="selected" aria-label="选择查看的组">
              <option v-for="s in visibleSamples" :value="s.id" :key="s.id">第 {{ s.id }} 组{{ gain(s) ? "　+" + gain(s) + " 人" : "" }}</option>
            </select>
          </div>
        </div>
        <div class="plans">
          <div v-for="s in strategies" :key="s.key" :class="['plan', s.key]">
            <div class="lab-row">
              <h3><span class="dot"></span>{{ s.name }}</h3>
              <span>{{ slotLabel(sample[s.key].slot) }} · {{ sample[s.key].assignments.length }} / {{ report.vacancies }} 人</span>
            </div>
            <div v-for="role in report.roles" :key="role.id" class="role">
              <span>{{ role.name }} <small>{{ role.skills[0] }}</small></span>
              <div class="seats">
                <template v-for="i in role.seats" :key="i">
                  <b v-if="occupant(sample[s.key], role.id, i)">{{ occupant(sample[s.key], role.id, i) }}</b>
                  <span v-else>空缺</span>
                </template>
              </div>
            </div>
          </div>
        </div>
        <h3>第 {{ sample.id }} 组报名名单 <small>按报名先后排序</small></h3>
        <div class="roster">
          <table>
            <thead><tr><th>编号</th><th>技能</th><th>空闲时段</th><th>顺序贪心</th><th>增广路匹配</th></tr></thead>
            <tbody>
              <tr v-for="c in sample.candidates" :key="c.id" :class="{ shifted: assigned(sample.arrival, c.id) !== assigned(sample.augmenting, c.id) }">
                <td>P{{ c.id }}</td><td>{{ c.skills.join("、") }}</td>
                <td>{{ c.slots.map(slotLabel).join("、") }}</td>
                <td>{{ assigned(sample.arrival, c.id) }}</td><td>{{ assigned(sample.augmenting, c.id) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>
  </main>
</template>

<style scoped>
.match-lab {
  --ink: #1d2844;
  --muted: #64728c;
  --line: #e2e7f2;
  --brand: #4659e8;
  width: min(100%, 1180px);
  margin: 32px auto 64px;
  color: var(--ink);
  line-height: 1.6;
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}
.match-lab :is(h1,h2,h3,p) { margin: 0; color: inherit; }
.match-lab h1 { font-size: 28px; line-height: 1.4; }
.match-lab h1 span { display: inline-block; font-size: 12px; font-weight: 500; vertical-align: middle; background: #e4e9ff; color: #384bb9; padding: 4px 10px; border-radius: 6px; margin-left: 5px; }
.match-lab h2 { font-size: 19px; }
.match-lab h3 { font-size: 15px; }
.match-lab p, .report-params { color: var(--muted); margin-top: 6px; }
.match-lab small { color: var(--muted); font-weight: 400; font-size: 12px; margin-left: 5px; }
.lab-heading, .lab-row, .choose, .role, .seats { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.lab-heading, .lab-row, .choose { flex-wrap: wrap; }
.lab-heading { margin-bottom: 22px; gap: 16px; }
.lab-sheet {
  padding: 22px 26px;
  background: white;
  border-radius: 18px;
  margin-bottom: 18px;
  border: 1px solid var(--line);
  box-shadow: 0 4px 20px #33447306;
}
.setup { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)) auto auto; align-items: end; gap: 18px; }
.setup label { font-weight: 600; }
.match-lab :is(input,button,select) { font: inherit; color: inherit; }
.match-lab :is(button,select,input[type=checkbox],summary) { cursor: pointer; }
.match-lab :is(button,input,select):disabled { opacity: .6; cursor: default; }
.match-lab :is(input,button,select,summary):focus-visible { outline: 3px solid #aeb8fe; outline-offset: 2px; }
.setup input, .choose select, .match-lab .lab-btn {
  border-radius: 10px;
  border: 1px solid #dce1ed;
  height: 42px;
  background: white;
  padding: 0 13px;
  font-weight: 500;
}
.setup input { display: block; width: 100%; margin-top: 7px; background: #fafbff; }
.match-lab svg { width: 18px; height: 18px; flex: none; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linejoin: round; stroke-linecap: round; }
.match-lab .lab-btn { display: inline-flex; align-items: center; justify-content: center; gap: 7px; padding: 0 18px; color: #35449a; }
.match-lab .lab-btn:hover { border-color: var(--brand); }
.match-lab .primary { color: white; background: var(--brand); border-color: var(--brand); box-shadow: 0 4px 10px #4659e82b; }
.match-lab .primary:hover { background: #3546cd; }
.match-lab .reset { height: 42px; border: 0; background: transparent; color: var(--muted); }
.match-lab .reset:hover { color: var(--brand); }
.match-lab .lab-error { margin-bottom: 16px; color: #bd3232; }
.match-lab .pending { color: #a0510b; }
.report-params { margin: 0; font-size: 13px; }
.metrics, .plans { display: grid; gap: 0; grid-template-columns: repeat(3,minmax(0,1fr)); margin: 20px 0; }
.metric { padding-right: 28px; }
.metric + .metric { padding-left: 28px; border-left: 1px solid var(--line); }
.metric:last-child { padding-right: 0; }
.arrival { --tone: #798da6; --tint: #eef3f8; --copy: #485e7b; }
.augmenting { --tone: var(--brand); --tint: #edf0ff; --copy: #3c4dd9; }
.value { color: var(--muted); font-size: 13px; margin-top: 12px; }
.value .lab-row { justify-content: flex-end; gap: 3px 9px; }
.value span { margin-right: auto; }
.value strong { color: var(--copy); font-size: 17px; }
.track { background: #eff2f8; height: 8px; border-radius: 8px; overflow: hidden; margin-top: 5px; }
.track > div { background: var(--tone); height: 100%; border-radius: inherit; }
.findings { border-radius: 10px; padding: 12px 16px; background: #f0f3ff; color: #364782; display: flex; align-items: center; gap: 10px; }
.findings b { color: #3346d1; }
.match-lab details { margin-top: 14px; font-size: 13px; line-height: 1.8; }
.match-lab summary { color: #4657ad; width: fit-content; }
.choose { gap: 12px; font-size: 13px; color: #47516b; }
.choose input { accent-color: var(--brand); vertical-align: middle; }
.choose select { height: 36px; min-width: 145px; }
.plans { gap: 18px; grid-template-columns: 1fr 1fr; }
.plan { border: 1px solid var(--line); border-radius: 12px; overflow: hidden; }
.plan .lab-row { font-size: 13px; padding: 14px 18px; background: var(--tint); color: var(--copy); }
.dot { display: inline-block; background: var(--tone); width: 9px; height: 9px; margin: 0 8px 1px 0; border-radius: 50%; }
.role { margin: 0 18px; padding: 10px 0; }
.role + .role { border-top: 1px solid #eff2f6; }
.seats > * { min-width: 45px; font-size: 13px; text-align: center; border-radius: 7px; padding: 3px 7px; }
.seats b { background: var(--tint); color: var(--copy); }
.seats span { border: 1px dashed #cbd2e2; color: #68758a; }
.roster { overflow-x: auto; margin-top: 12px; border: 1px solid var(--line); border-radius: 10px; }
.match-lab table { width: 100%; border-collapse: collapse; min-width: 650px; font-size: 13px; }
.match-lab :is(td,th) { text-align: left; padding: 11px 14px; border: 0; }
.match-lab th { background: #f6f8fc; color: #4a5873; font-weight: 500; }
.match-lab td { border-top: 1px solid #edf0f7; }
.shifted td:last-child { color: #3c4dd9; font-weight: 600; }
@media (max-width: 980px) {
  .setup { grid-template-columns: repeat(3,minmax(0,1fr)); gap: 12px; }
  .metric { padding-right: 14px; }
  .metric + .metric { padding-left: 14px; }
  .lab-sheet { padding: 18px; }
}
@media (max-width: 780px) {
  .match-lab { margin-top: 18px; }
  .match-lab h1 { font-size: 24px; }
  .metrics, .plans { grid-template-columns: minmax(0,1fr); gap: 16px; }
  .metric { padding: 0; }
  .metric + .metric { border: 0; padding: 0; }
  .metric .value { margin-top: 5px; }
  .choose { width: 100%; }
}
@media (max-width: 570px) {
  .lab-sheet { padding: 15px; border-radius: 14px; }
  .setup { grid-template-columns: 1fr 1fr; }
  .setup label:nth-child(3) { grid-column: 1/-1; }
  .setup label small { display: block; margin-left: 0; }
  .match-lab .primary { padding: 0 8px; }
  .role { margin: 0 12px; }
  .role small { display: block; margin-left: 0; }
  .plan .lab-row { padding: 10px 12px; }
  .track { height: 6px; }
}
</style>
