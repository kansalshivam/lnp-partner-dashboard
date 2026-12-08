import { defineConfig } from "vitest/config";
import type { Plugin } from "vite";
import react from "@vitejs/plugin-react";

// In development the pages talk to the dashboard service on :8099 through this proxy, so the login cookie and the
// API share one origin, as they do when the service serves the built pages.
const service = "http://localhost:8099";

/** Puts the script and the styles inside the page: one file that opens in a browser with nothing to install. */
function oneFile(): Plugin {
  return {
    name: "one-file",
    enforce: "post",
    generateBundle: {
      order: "post",
      handler(_, bundle) {
        const page = bundle["index.html"];
        if (page?.type !== "asset") return;
        let html = String(page.source).replace(/\s*<(base|link|script)\b[^>]*>(<\/script>)?/g, "");
        for (const [name, f] of Object.entries(bundle)) {
          if (name === "index.html") continue;
          // The fonts are left out of the preview: it uses the computer's own.
          if (f.type === "asset" && name.endsWith(".css")) {
            const css = String(f.source).replace(/@font-face\s*{[^}]*}/g, "");
            html = html.replace("</head>", () => `<style>${css}</style></head>`);
          }
          if (f.type === "chunk") {
            const js = f.code.replace(/<\/script/g, "<\\/script");
            html = html.replace("</body>", () => `<script type="module">${js}</script></body>`);
          }
          delete bundle[name];
        }
        page.source = html;
        page.fileName = "preview.html";
      },
    },
  };
}

export default defineConfig(({ mode }) => ({
  plugins: mode === "preview" ? [react(), oneFile()] : [react()],
  server: { port: 5180, proxy: { "/v1": service, "/oauth2": service, "/login": service, "/logout": service } },
  // Relative asset paths: the page's <base href> (set by the dashboard service to its context path) decides where they
  // load from, so the same build works at / or under any path.
  base: "./",
  publicDir: mode === "preview" ? false : "public",
  build:
    mode === "preview"
      ? { outDir: "..", emptyOutDir: false, assetsInlineLimit: 100_000, rollupOptions: { output: { inlineDynamicImports: true } } }
      : // No inlined assets: the service's Content-Security-Policy allows fonts and images only from its own origin.
        { outDir: "dist", assetsInlineLimit: 0 },
  test: { environment: "jsdom", include: ["src/**/*.test.{ts,tsx}"] },
}));
