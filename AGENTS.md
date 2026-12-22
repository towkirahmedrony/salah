
<!-- BEGIN: vps-first -->

## VPS-first — এই ফোল্ডারে install/build কোরো না

এই ফোল্ডার ফোনে রাখা আছে **শুধু রেফারেন্স** হিসেবে। আসল কাজ হয় ক্লাউড VPS-এ।

- **VPS:** InstaBox MCP → machine `silent-planet-3324`, workspace `/data/workspace`.
  এই রিপোর VPS কপি সাধারণত `/data/workspace/ws/<repo-name>`; বড় আর্কাইভ `/data/archive/`.
- **নিষিদ্ধ (ফোনে):** `npm install`, `pnpm install`, `yarn`, `npm ci`, `next build`,
  `vite build`, `tsc -p`, `gradle`, `docker build` — যেকোনো dependency install বা production build।
  ফোনে মাত্র ~1–1.8 GB RAM free; install/build শুরু করলেই OpenCode server OOM-এ মারা যায়।
- **নিষিদ্ধ (ফোনে):** VPS → local বাল্ক কপি (`scp`/`rsync`/`cp -r` of `node_modules`, build
  artifacts, বা বড় ডেটাসেট)। VPS-এই কাজ করো।
- **অনুমোদিত (ফোনে):** ছোট টেক্সট ফাইল পড়া/লেখা, `git status`/`diff`/`log`, কনফিগ এডিট,
  এবং ছোট (<5 MB) ফাইল `~/bin/instabox cp` দিয়ে ট্রান্সফার।
- `node_modules`, `.next`, `dist`, `build` এই ফোল্ডারে ইচ্ছাকৃতভাবে **মুছে ফেলা হয়েছে**
  (2026-12-20)। দরকার হলে VPS-এ `pnpm i` চালাও।
- ফোনের হোম 2026-12-20-এ 7.5 GB → 1.5 GB করা হয়েছে। আবার ভারী ডিরেক্টরি জমাতে দিও না।

<!-- END: vps-first -->
