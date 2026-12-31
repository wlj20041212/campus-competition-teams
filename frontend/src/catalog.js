import teamCover from "./assets/asia-students.jpg";
import aiCover from "./assets/ai-photo.jpg";
import designCover from "./assets/design-photo.jpg";

export const categories = ["软件开发", "人工智能", "创新创业", "数据分析", "视觉设计", "其他"];
export const banners = [
  {
    title: "全国大学生数学建模竞赛", keyword: "数学建模", category: "数据分析",
    description: "找队友一起分析赛题、建立模型、编程求解和撰写论文。",
    theme: "software", photo: teamCover, source: "赛事官网", url: "https://www.mcm.edu.cn/"
  },
  {
    title: "甘肃省大学生数据挖掘与智慧气象人工智能编程挑战赛", keyword: "数据挖掘", category: "人工智能",
    description: "围绕数据处理、特征提取和模型评估寻找队友。",
    theme: "data", photo: aiCover, source: "兰州大学赛事通知",
    url: "https://atmos.lzu.edu.cn/html/dqxy/lddqxy/shouye/tongzhigg/2113807520224108545.html"
  },
  {
    title: "全国大学生电子商务“创新、创意及创业”挑战赛", keyword: "三创赛", category: "创新创业",
    description: "从用户调研到产品原型，组队打磨电商项目和路演方案。",
    theme: "design", photo: designCover, source: "赛事官网", url: "https://www.3chuang.net/"
  }
];

export function coverForCategory(category) {
  return banners.find(banner => banner.category === category)?.photo || (category === "视觉设计" ? designCover : teamCover);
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
