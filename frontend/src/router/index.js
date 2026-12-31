import { createRouter, createWebHistory } from "vue-router";
import { currentUser } from "../session.js";

const routes = [
  { path: "/", name: "home", component: () => import("../views/HomeView.vue") },
  { path: "/experiments", name: "experiments", component: () => import("../views/ExperimentView.vue") },
  { path: "/teams/:id/workspace", name: "workspace", meta: { login: true }, component: () => import("../views/WorkspaceView.vue"), props: true },
  { path: "/teams/new", name: "create", meta: { login: true }, component: () => import("../views/ActivityCreateView.vue") },
  { path: "/teams/:id", name: "detail", component: () => import("../views/ActivityDetailView.vue"), props: true },
  { path: "/teams/:id/edit", name: "edit-team", meta: { login: true }, component: () => import("../views/ActivityCreateView.vue") },
  { path: "/mine", name: "mine", meta: { login: true }, component: () => import("../views/MyActivitiesView.vue") },
  { path: "/notifications", name: "notifications", meta: { login: true }, component: () => import("../views/NotificationsView.vue") },
  { path: "/admin", name: "admin", meta: { login: true, admin: true }, component: () => import("../views/AdminView.vue") },
  { path: "/profile/edit", name: "edit-profile", meta: { login: true }, component: () => import("../views/ProfileEditView.vue") },
  { path: "/profile/email", name: "bind-email", meta: { login: true }, component: () => import("../views/AuthView.vue") },
  { path: "/members/:username", name: "profile", component: () => import("../views/ProfileView.vue"), props: true },
  { path: "/auth", name: "auth", component: () => import("../views/AuthView.vue") },
  { path: "/:pathMatch(.*)*", redirect: "/" }
];
const router = createRouter({
  history: createWebHistory(), routes,
  scrollBehavior: (to, from, savedPosition) => savedPosition ||
    (to.hash ? { el: to.hash, top: 16 } : { top: 0 })
});
router.beforeEach(to => {
  if (to.meta.login && !currentUser.value) return { name: "auth", query: { next: to.fullPath } };
  if (currentUser.value?.bindingRequired && to.name !== "bind-email") {
    return { name: "bind-email", query: { next: to.fullPath } };
  }
  if (to.name === "bind-email" && !currentUser.value?.bindingRequired) return { name: "edit-profile" };
  if (to.meta.admin && !currentUser.value?.admin) return { name: "home" };
});
export default router;
