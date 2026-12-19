(() => {
  const pairScreen = document.getElementById("pairScreen");
  const workspaceScreen = document.getElementById("workspaceScreen");
  const qrCanvas = document.getElementById("qrCanvas");
  const pairCodeText = document.getElementById("pairCodeText");
  const refreshQrBtn = document.getElementById("refreshQrBtn");
  const demoPreviewBtn = document.getElementById("demoPreviewBtn");
  const unlinkBtn = document.getElementById("unlinkBtn");
  const themeToggleBtn = document.getElementById("themeToggleBtn");
  const chatListEl = document.getElementById("chatList");
  const chatSearchInput = document.getElementById("chatSearchInput");
  const activeChatTitle = document.getElementById("activeChatTitle");
  const messagesArea = document.getElementById("messagesArea");
  const composerForm = document.getElementById("composerForm");
  const composerInput = document.getElementById("composerInput");

  let activeSessionId = "";
  let activeChatId = "general";

  const previewThreads = [
    {
      id: "general",
      name: "ChatWave Linked Workspace",
      last: "Session ready for Firestore Web sync",
      messages: [
        { dir: "in", text: "Welcome to ChatWave Web Companion. Scan the QR from Android > Profile > Linked Devices to attach your live Firestore account." },
        { dir: "out", text: "Ready! End-to-end session pairing payload format: chatwave://web?s=<session>&k=<key>" }
      ]
    }
  ];

  function randomHex(len) {
    const bytes = new Uint8Array(len / 2);
    crypto.getRandomValues(bytes);
    return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
  }

  // Deterministic visual matrix representation for the pairing payload
  function drawPairingMatrix(payload) {
    const ctx = qrCanvas.getContext("2d");
    const size = qrCanvas.width;
    const cells = 25;
    const cell = Math.floor(size / cells);
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, size, size);

    ctx.fillStyle = "#008069";
    let seed = 2166136261;
    for (let i = 0; i < payload.length; i++) {
      seed ^= payload.charCodeAt(i);
      seed = Math.imul(seed, 16777619) >>> 0;
    }

    const drawFinder = (ox, oy) => {
      for (let y = 0; y < 7; y++) {
        for (let x = 0; x < 7; x++) {
          const border = x === 0 || x === 6 || y === 0 || y === 6;
          const core = x >= 2 && x <= 4 && y >= 2 && y <= 4;
          if (border || core) ctx.fillRect((ox + x) * cell, (oy + y) * cell, cell, cell);
        }
      }
    };
    drawFinder(0, 0);
    drawFinder(cells - 7, 0);
    drawFinder(0, cells - 7);

    ctx.fillStyle = "#102027";
    for (let y = 0; y < cells; y++) {
      for (let x = 0; x < cells; x++) {
        const inFinder = (x < 8 && y < 8) || (x >= cells - 8 && y < 8) || (x < 8 && y >= cells - 8);
        if (inFinder) continue;
        seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
        if ((seed & 1) === 1) ctx.fillRect(x * cell, y * cell, cell, cell);
      }
    }
  }

  function generateSession() {
    activeSessionId = randomHex(12);
    const key = randomHex(16);
    const payload = `chatwave://web?s=${activeSessionId}&k=${key}`;
    drawPairingMatrix(payload);
    pairCodeText.textContent = `Session: ${activeSessionId}`;
  }

  function renderChats(filter = "") {
    chatListEl.innerHTML = "";
    previewThreads
      .filter((t) => t.name.toLowerCase().includes(filter.toLowerCase()))
      .forEach((thread) => {
        const li = document.createElement("li");
        li.className = "chat-item" + (thread.id === activeChatId ? " active" : "");
        li.innerHTML = `<div class="chat-item-name"></div><div class="chat-item-last"></div>`;
        li.querySelector(".chat-item-name").textContent = thread.name;
        li.querySelector(".chat-item-last").textContent = thread.last;
        li.addEventListener("click", () => {
          activeChatId = thread.id;
          renderChats(chatSearchInput.value);
          renderMessages();
        });
        chatListEl.appendChild(li);
      });
  }

  function renderMessages() {
    const thread = previewThreads.find((t) => t.id === activeChatId) || previewThreads[0];
    activeChatTitle.textContent = thread.name;
    messagesArea.innerHTML = "";
    thread.messages.forEach((m) => {
      const div = document.createElement("div");
      div.className = `msg ${m.dir}`;
      div.textContent = m.text;
      messagesArea.appendChild(div);
    });
    messagesArea.scrollTop = messagesArea.scrollHeight;
  }

  refreshQrBtn.addEventListener("click", generateSession);
  demoPreviewBtn.addEventListener("click", () => {
    pairScreen.classList.add("hidden");
    workspaceScreen.classList.remove("hidden");
    renderChats();
    renderMessages();
  });
  unlinkBtn.addEventListener("click", () => {
    workspaceScreen.classList.add("hidden");
    pairScreen.classList.remove("hidden");
    generateSession();
  });
  themeToggleBtn.addEventListener("click", () => document.body.classList.toggle("dark"));
  chatSearchInput.addEventListener("input", (e) => renderChats(e.target.value));
  composerForm.addEventListener("submit", (e) => {
    e.preventDefault();
    const text = composerInput.value.trim();
    if (!text) return;
    const thread = previewThreads.find((t) => t.id === activeChatId);
    if (!thread) return;
    thread.messages.push({ dir: "out", text });
    thread.last = text;
    composerInput.value = "";
    renderChats(chatSearchInput.value);
    renderMessages();
  });

  generateSession();
})();
