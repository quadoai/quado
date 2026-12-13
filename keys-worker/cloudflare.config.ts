// The key Worker: Polar says a payment cleared, this mints the Quado key (the same format
// tools/mint-licence.sh makes), keeps a record, shows it on the thank you page and emails it.
// Deploy: cd keys-worker && npm install && cf deploy --secrets-file <file outside the repo>
// Secrets (never in the repo): SIGNING_KEY (PKCS8 DER, base64) and POLAR_WEBHOOK_SECRET.
import { bindings, defineConfig } from "cf/config";

export default defineConfig({
  worker: {
    name: "quado-keys",
    compatibilityDate: "2026-11-01",
    entrypoint: "./src/index.ts",
    domains: ["keys.quadoai.com"],
    workersDev: false,
    env: {
      DB: bindings.d1({ name: "quado-keys" }),
      EMAIL: bindings.sendEmail({ allowedSenderAddresses: ["keys@quadoai.com"] }),
      SIGNING_KEY: bindings.secret(),
      POLAR_WEBHOOK_SECRET: bindings.secret(),
      // Accounts (7.9): Polar calls for in app checkout and restore, and the sealed sync files.
      POLAR_TOKEN: bindings.secret(),
      // The sealed sync files (ciphertext only, Plus and Ultra), on since 2026-11-27.
      SYNC: bindings.r2({ name: "quado-sync" }),
      // "production" since 2026-11-27: keys are signed with the real key and unlock the app. For
      // sandbox testing set "sandbox" and deploy with ~/.config/quado/keys-worker-sandbox.json,
      // whose sandbox key the app never accepts.
      MODE: bindings.text("production"),
    },
    // Off for privacy (7.9): stored invocation logs can hold request details such as addresses.
    // Debug live with `npx wrangler tail quado-keys`, which keeps nothing.
    observability: { enabled: false },
  },
});
