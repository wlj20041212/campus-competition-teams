import { ref } from "vue";
import { api } from "./api.js";

export const currentUser = ref(null);
export const unreadNotices = ref(0);

export async function restoreSession() {
  try {
    currentUser.value = await api("/session");
  } catch {
    currentUser.value = null;
  }
}

export async function refreshUnread() {
  const username = currentUser.value?.username;
  if (!username || currentUser.value.bindingRequired) {
    unreadNotices.value = 0;
    return;
  }
  try {
    const result = await api("/notifications/unread");
    if (currentUser.value?.username === username) unreadNotices.value = result.unread;
  } catch (error) {
    if (error.status === 401 && currentUser.value?.username === username) {
      currentUser.value = null;
      unreadNotices.value = 0;
    }
  }
}
