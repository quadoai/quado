// Publishes ../site (plain HTML, no build) as an assets-only Worker on quadoai.com.
// Deploy: cd site-deploy && npm install && cf deploy ../site
import { defineConfig } from "cf/config";

export default defineConfig({
  worker: {
    name: "quado-site",
    compatibilityDate: "2026-11-01",
    domains: ["quadoai.com", "www.quadoai.com"],
    workersDev: false,
  },
});
