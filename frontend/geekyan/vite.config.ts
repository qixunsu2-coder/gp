import { defineConfig } from "vite";
import uni from "@dcloudio/vite-plugin-uni";

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [uni()],
  server: {
    host: "0.0.0.0",
    hmr: { overlay: false },
    // 开发时接口代理：浏览器请求 /geekyan、/login 会被转发到本地后端，避免跨域
    proxy: {
      "/geekyan": {
        target: "http://localhost:8080",
        changeOrigin: true,
      },
      "/login": {
        target: "http://localhost:8080",
        changeOrigin: true,
      },
    },
  },
});
