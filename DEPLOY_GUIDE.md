# ChatWave — Online Web & Phone OTP Launch Guide

**Project ID:** `gen-lang-client-0334424259`  
**Android Package:** `com.aistudio.chatwave.mxyz`  
**Debug SHA-1:** `47:97:C6:33:67:3E:38:F1:E5:74:8A:69:FC:3A:EA:39:DB:FA:33:5F`  
**Live Desktop Web URL:** `https://gen-lang-client-0334424259.web.app`

---

## Option A: Instant Desktop Web (Zero Deploy / Already Ready!)
1. Open **ChatWave** on your phone.
2. Go to **Profile → Linked Devices**.
3. Tap **Start Instant Web Link**.
4. Open the shown URL in any browser on your laptop/PC (same Wi-Fi or Hotspot) and enter the **6-digit PIN** — OR tap **Share Link** / **Open Live Web in Browser**.

---

## Option B: 100% Online Cloud Hosting (Works Across Any Network — Browser Only!)
No local computer setup needed — use **Google Cloud Shell** right in your browser:

1. **Enable Phone Sign-In & Add SHA-1**
   - Open: https://console.firebase.google.com/project/gen-lang-client-0334424259/authentication/providers
   - Enable **Phone** → Save. *(Tip: add test phone numbers under "Phone numbers for testing" for free instant login testing without SMS charges.)*
   - Open: https://console.firebase.google.com/project/gen-lang-client-0334424259/settings/general
   - Under **Your apps → `com.aistudio.chatwave.mxyz`**, click **Add fingerprint** and paste:
     ```
     47:97:C6:33:67:3E:38:F1:E5:74:8A:69:FC:3A:EA:39:DB:FA:33:5F
     ```

2. **Deploy Hosting, Functions & Storage from Browser (Google Cloud Shell)**
   - Open: https://shell.cloud.google.com
   - Upload this project ZIP using the **⋮ More → Upload** button, unzip it, and run:
     ```bash
     cd <unzipped-folder>
     bash deploy-chatwave-web.sh
     ```
   - When finished, your live 24/7 desktop web companion is online at:
     **https://gen-lang-client-0334424259.web.app**

3. **Authorized Domains Check**
   - Open: https://console.firebase.google.com/project/gen-lang-client-0334424259/authentication/settings
   - Ensure `gen-lang-client-0334424259.web.app` is listed under **Authorized domains**.
