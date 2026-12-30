import teamCover from "./assets/asia-students.jpg";
import aiCover from "./assets/ai-photo.jpg";
import designCover from "./assets/design-photo.jpg";

export const categories = ["软件开发", "人工智能", "创新创业", "数据分析", "视觉设计", "其他"];
export const banners = [
  { title: "找队友，一起做出作品", description: "浏览正在招募的竞赛队伍，找到可以发挥你所长的岗位。", category: "", theme: "software", photo: teamCover },
  { title: "人工智能应用挑战", description: "与队友完成数据整理、模型评测和应用演示。", category: "人工智能", theme: "data", photo: aiCover },
  { title: "数字媒体创意设计", description: "招募创意、交互和视觉设计伙伴，一起完成参赛作品。", category: "视觉设计", theme: "design", photo: designCover }
];

export function coverForCategory(category) {
  return banners.find(banner => banner.category === category)?.photo || teamCover;
}
export const categoryIcons = {
  "软件开发": "fas fa-code", "人工智能": "fas fa-brain", "创新创业": "fas fa-lightbulb",
  "数据分析": "fas fa-chart-bar", "视觉设计": "fas fa-palette"
};
export const statusLabels = {
  PENDING: "待审核", APPROVED: "已录取", REJECTED: "未通过",
  WITHDRAWN: "已撤回", LEFT: "已退出", CLOSED: "招募已关闭"
};

const days = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"];
const periods = ["上午", "下午", "晚上"];
export const availability = days.map((day, index) => ({
  day, slots: periods.map((label, period) => ({ code: (index + 1) + "-" + period, label }))
}));

export function slotLabel(code) {
  const [day, period] = code.split("-").map(Number);
  return days[day - 1] + periods[period];
}
export function parseSkills(text) {
  return text.split(/[,，、]/).map(skill => skill.trim()).filter(Boolean);
}
export function vacancies(team) {
  return team.roles.reduce((total, role) => total + role.seats - role.filled, 0);
}
export function today() {
  return new Date().toLocaleDateString("sv-SE");
}
export function teamStatus(team) {
  if (team.hidden) return "已下架";
  if (team.closed) return "已关闭";
  if (team.deadline < today()) return "已截止";
  return vacancies(team) ? "招募中" : "已满员";
}
