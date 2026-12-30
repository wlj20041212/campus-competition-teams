import { createApp } from "vue";
import App from "./App.vue";
import router from "./router";
import "./styles/global.css";
import "./styles/competition.css";
import "./styles/platform.css";
import { restoreSession } from "./session.js";

restoreSession().finally(() => createApp(App).use(router).mount("#app"));
