(function () {
    var SUPPORT = {
        btc: { label: "BTC Network (Native SegWit)", address: "bc1q7r5hnwsxkz9krrekkwvs0xalapumsjca27su4j" },
        bnb: { label: "BNB Smart Chain (BEP20)", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        polygon: { label: "Polygon Network (POL / MATIC)", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        ethereum: { label: "Ethereum Network (ERC20)", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        usdc: { label: "USDC · Ethereum / Polygon / BNB", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" },
        usdt: { label: "USDT · Ethereum / Polygon / BNB", address: "0x5a696aa4e9d9a83b25198151cf37a5c8c4621f34" }
    };

    var DEFAULT_THEME = "#3B82F6";
    var T9_MAP = {
        a: "2", b: "2", c: "2",
        d: "3", e: "3", f: "3",
        g: "4", h: "4", i: "4",
        j: "5", k: "5", l: "5",
        m: "6", n: "6", o: "6",
        p: "7", q: "7", r: "7", s: "7",
        t: "8", u: "8", v: "8",
        w: "9", x: "9", y: "9", z: "9"
    };

    var snapshot = {
        hasCallLogRead: false,
        hasCallLogWrite: false,
        hasContactsRead: false,
        hasCallPhone: false,
        hasPhoneState: false,
        isDefaultDialer: false,
        sdkInt: 19,
        calls: [],
        contacts: [],
        sims: [],
        speedDials: {},
        selectedSimSlot: -1,
        dtmfSound: true,
        missedCount: 0,
        totalCalls: 0,
        totalContacts: 0,
        activeCall: null
    };

    var dialValue = "";
    var activeCallFilter = "all";
    var recentsQuery = "";
    var activeContactFilter = "all";
    var contactsQuery = "";
    var activeDetail = null;
    var speedTarget = null;
    var confirmCallback = null;
    var toastTimer = 0;
    var callTimerInterval = 0;
    var dtmfPadVisible = false;

    function $(id) {
        return document.getElementById(id);
    }

    function showToast(msg) {
        var toast = $("toast");
        toast.textContent = msg;
        toast.className = "toast show";
        window.clearTimeout(toastTimer);
        toastTimer = window.setTimeout(function () {
            toast.className = "toast";
        }, 2300);
    }

    function validHex(value) {
        var hex = (value || "").replace(/\s/g, "");
        if (hex && hex.charAt(0) !== "#") hex = "#" + hex;
        return /^#[0-9a-fA-F]{6}$/.test(hex) ? hex.toUpperCase() : null;
    }

    function applyTheme(value, save) {
        var hex = validHex(value);
        if (!hex) return false;
        var r = parseInt(hex.substr(1, 2), 16);
        var g = parseInt(hex.substr(3, 2), 16);
        var b = parseInt(hex.substr(5, 2), 16);
        var lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
        var onAccent = lum > 0.56 ? "#0b0e17" : "#ffffff";

        var root = document.documentElement;
        root.style.setProperty("--accent", hex);
        root.style.setProperty("--accent-rgb", r + "," + g + "," + b);
        root.style.setProperty("--accent-dim", "rgba(" + r + "," + g + "," + b + ",0.16)");
        root.style.setProperty("--on-accent", onAccent);

        $("themePreview").style.backgroundColor = hex;
        $("themeHex").value = hex;
        if (save) {
            try { localStorage.setItem("uniqueSelectPhone.theme", hex); } catch (ignored) {}
            if (window.AndroidPhone) AndroidPhone.saveThemeColor(hex);
        }
        return true;
    }

    function escapeHtml(str) {
        return String(str || "")
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;");
    }

    function toT9(text) {
        var s = String(text || "").toLowerCase();
        var out = "";
        for (var i = 0; i < s.length; i++) {
            var ch = s.charAt(i);
            if (ch >= "0" && ch <= "9") out += ch;
            else if (T9_MAP[ch]) out += T9_MAP[ch];
        }
        return out;
    }

    function digitsOnly(text) {
        return String(text || "").replace(/[^0-9+*#]/g, "");
    }

    function formatCallTime(ts) {
        if (!ts) return "";
        var d = new Date(ts);
        var now = new Date();
        var hh = d.getHours();
        var mm = d.getMinutes();
        var timeStr = (hh < 10 ? "0" : "") + hh + ":" + (mm < 10 ? "0" : "") + mm;
        if (d.toDateString() === now.toDateString()) {
            return "Today " + timeStr;
        }
        var yesterday = new Date(now.getTime() - 86400000);
        if (d.toDateString() === yesterday.toDateString()) {
            return "Yesterday " + timeStr;
        }
        var months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
        return months[d.getMonth()] + " " + d.getDate() + " · " + timeStr;
    }

    function formatDuration(sec) {
        var s = Number(sec || 0);
        if (s <= 0) return "0s";
        var h = Math.floor(s / 3600);
        var m = Math.floor((s % 3600) / 60);
        var r = s % 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + r + "s";
        return r + "s";
    }

    function callTypeMeta(type) {
        if (type === 2) return { glyph: "↗", label: "Outgoing", cls: "outgoing" };
        if (type === 3) return { glyph: "✕", label: "Missed", cls: "missed" };
        if (type === 4) return { glyph: "◌", label: "Voicemail", cls: "" };
        if (type === 5) return { glyph: "⊘", label: "Rejected", cls: "missed" };
        if (type === 6) return { glyph: "⊘", label: "Blocked", cls: "missed" };
        return { glyph: "↙", label: "Incoming", cls: "" };
    }

    function switchTab(tabId) {
        var btns = document.querySelectorAll(".tab-btn");
        for (var i = 0; i < btns.length; i++) {
            var active = btns[i].getAttribute("data-tab") === tabId;
            btns[i].className = "tab-btn" + (active ? " active" : "");
        }
        var panels = document.querySelectorAll(".tab-panel");
        for (var j = 0; j < panels.length; j++) {
            var show = panels[j].id === tabId;
            panels[j].className = "tab-panel" + (show ? " active" : "");
        }
    }

    function openModal(id) {
        $(id).style.display = "flex";
    }

    function closeModal(id) {
        $(id).style.display = "none";
    }

    function closeAllModals() {
        var overlays = document.querySelectorAll(".modal-overlay");
        for (var i = 0; i < overlays.length; i++) {
            if (overlays[i].id !== "inCallModal") {
                overlays[i].style.display = "none";
            }
        }
    }

    function setDialValue(val) {
        dialValue = String(val || "").slice(0, 32);
        $("dialInput").value = dialValue;
        $("btnPasteOrSave").textContent = dialValue ? "Save" : "Paste";
        renderT9Matches();
    }

    function appendDigit(ch) {
        if (dialValue.length >= 32) return;
        if (window.AndroidPhone) AndroidPhone.playTone(ch);
        setDialValue(dialValue + ch);
    }

    function placeDialCall(number) {
        var num = String(number || dialValue || "").trim();
        if (!num) {
            var calls = snapshot.calls || [];
            if (calls.length > 0 && calls[0].number) {
                setDialValue(calls[0].number);
                showToast("Loaded last number. Tap Call again.");
            } else {
                showToast("Enter a phone number first.");
            }
            return;
        }
        if (window.AndroidPhone) {
            AndroidPhone.placeCall(num, snapshot.selectedSimSlot);
        }
    }

    function renderT9Matches() {
        var strip = $("t9MatchStrip");
        while (strip.firstChild) strip.removeChild(strip.firstChild);

        var q = digitsOnly(dialValue);
        if (!q) {
            var hintRow = document.createElement("div");
            hintRow.className = "t9-hint-row";
            var txt = document.createElement("span");
            txt.className = "t9-hint-text";
            txt.textContent = "Hold 0 for +, 1 Voicemail, 2–9 Speed Dial";
            hintRow.appendChild(txt);

            var calls = snapshot.calls || [];
            if (calls.length > 0 && calls[0].number) {
                var recall = document.createElement("button");
                recall.type = "button";
                recall.className = "t9-recall-btn";
                recall.textContent = "Last: " + (calls[0].name || calls[0].number);
                recall.addEventListener("click", function () {
                    setDialValue(calls[0].number);
                });
                hintRow.appendChild(recall);
            }
            strip.appendChild(hintRow);
            return;
        }

        var qDigits = q.replace(/[^0-9]/g, "");
        var contacts = snapshot.contacts || [];
        var matches = [];
        for (var i = 0; i < contacts.length; i++) {
            var c = contacts[i];
            var nameT9 = toT9(c.displayName);
            var numClean = String(c.primaryPhone || "").replace(/[^0-9+*#]/g, "");
            var numDigits = numClean.replace(/[^0-9]/g, "");
            if ((qDigits && nameT9.indexOf(qDigits) !== -1) || numClean.indexOf(q) !== -1 || (qDigits && numDigits.indexOf(qDigits) !== -1)) {
                matches.push(c);
                if (matches.length >= 2) break;
            }
        }

        if (matches.length === 0) {
            var row = document.createElement("div");
            row.className = "t9-hint-row";
            var noMatch = document.createElement("span");
            noMatch.className = "t9-hint-text";
            noMatch.textContent = "Tap Call to dial " + dialValue;
            row.appendChild(noMatch);
            strip.appendChild(row);
            return;
        }

        var list = document.createElement("div");
        list.className = "t9-match-list";
        for (var m = 0; m < matches.length; m++) {
            (function (c) {
                var chip = document.createElement("button");
                chip.type = "button";
                chip.className = "t9-match-chip";
                chip.innerHTML =
                    '<div class="t9-match-meta">' +
                        '<span class="t9-match-name">' + escapeHtml(c.displayName) + "</span>" +
                        '<span class="t9-match-num">' + escapeHtml(c.primaryPhone) + "</span>" +
                    "</div>" +
                    '<span class="t9-match-dial">☎</span>';
                chip.addEventListener("click", function () {
                    setDialValue(c.primaryPhone);
                    placeDialCall(c.primaryPhone);
                });
                list.appendChild(chip);
            })(matches[m]);
        }
        strip.appendChild(list);
    }

    function renderRecents() {
        var box = $("recentsList");
        while (box.firstChild) box.removeChild(box.firstChild);

        if (!snapshot.hasCallLogRead) {
            var perm = document.createElement("div");
            perm.className = "empty-state-box";
            perm.innerHTML = '<div class="empty-glyph">⚑</div><div class="empty-title">Allow Call Log permission to view recent calls.</div>';
            var btn = document.createElement("button");
            btn.type = "button";
            btn.className = "btn-grant-mini";
            btn.textContent = "Allow Access";
            btn.addEventListener("click", function () {
                if (window.AndroidPhone) AndroidPhone.requestPermissions();
            });
            perm.appendChild(btn);
            box.appendChild(perm);
            $("recentsShowing").textContent = "Locked";
            return;
        }

        var calls = snapshot.calls || [];
        var q = recentsQuery.toLowerCase().trim();
        var filtered = [];
        for (var i = 0; i < calls.length; i++) {
            var c = calls[i];
            if (activeCallFilter === "missed" && c.type !== 3 && c.type !== 5 && c.type !== 6) continue;
            if (activeCallFilter === "incoming" && c.type !== 1) continue;
            if (activeCallFilter === "outgoing" && c.type !== 2) continue;
            if (q) {
                var hay = ((c.name || "") + " " + (c.number || "")).toLowerCase();
                if (hay.indexOf(q) === -1) continue;
            }
            filtered.push(c);
        }

        $("recentsShowing").textContent = filtered.length + (filtered.length === 1 ? " call" : " calls");

        if (filtered.length === 0) {
            var empty = document.createElement("div");
            empty.className = "empty-state-box";
            empty.innerHTML = '<div class="empty-glyph">◌</div><div class="empty-title">' +
                (q || activeCallFilter !== "all" ? "No matching calls." : "No recent calls yet.") +
                "</div>";
            box.appendChild(empty);
            return;
        }

        for (var j = 0; j < filtered.length; j++) {
            (function (call) {
                var metaInfo = callTypeMeta(call.type);
                var row = document.createElement("div");
                row.className = "list-row";

                var icon = document.createElement("div");
                icon.className = "row-badge-icon " + metaInfo.cls;
                icon.textContent = metaInfo.glyph;

                var meta = document.createElement("div");
                meta.className = "row-meta";
                var title = document.createElement("div");
                title.className = "row-title" + (metaInfo.cls === "missed" ? " missed" : "");
                title.textContent = call.name || call.number || "Unknown";
                var sub = document.createElement("div");
                sub.className = "row-sub";
                var parts = [metaInfo.label];
                if (call.number && call.name) parts.push(call.number);
                if (call.duration > 0) parts.push(formatDuration(call.duration));
                if (call.date) parts.push(formatCallTime(call.date));
                sub.textContent = parts.join(" · ");
                meta.appendChild(title);
                meta.appendChild(sub);

                var acts = document.createElement("div");
                acts.className = "row-actions";
                if (call.number) {
                    var dialBtn = document.createElement("button");
                    dialBtn.type = "button";
                    dialBtn.className = "mini-action-btn dial-btn";
                    dialBtn.textContent = "☎";
                    dialBtn.title = "Call " + call.number;
                    dialBtn.addEventListener("click", function (ev) {
                        ev.stopPropagation();
                        placeDialCall(call.number);
                    });
                    acts.appendChild(dialBtn);
                }

                row.appendChild(icon);
                row.appendChild(meta);
                row.appendChild(acts);
                row.addEventListener("click", function () {
                    openCallDetail(call);
                });
                box.appendChild(row);
            })(filtered[j]);
        }
    }

    function findSpeedDialForNumber(number) {
        var clean = digitsOnly(number);
        var sd = snapshot.speedDials || {};
        for (var k = 2; k <= 9; k++) {
            var entry = sd[String(k)];
            if (entry && digitsOnly(entry.number) === clean && clean) {
                return k;
            }
        }
        return 0;
    }

    function renderContacts() {
        var box = $("contactsList");
        while (box.firstChild) box.removeChild(box.firstChild);

        if (!snapshot.hasContactsRead) {
            var perm = document.createElement("div");
            perm.className = "empty-state-box";
            perm.innerHTML = '<div class="empty-glyph">⚑</div><div class="empty-title">Allow Contacts permission to browse and speed-dial contacts.</div>';
            var btn = document.createElement("button");
            btn.type = "button";
            btn.className = "btn-grant-mini";
            btn.textContent = "Allow Access";
            btn.addEventListener("click", function () {
                if (window.AndroidPhone) AndroidPhone.requestPermissions();
            });
            perm.appendChild(btn);
            box.appendChild(perm);
            $("contactsShowing").textContent = "Locked";
            return;
        }

        var contacts = snapshot.contacts || [];
        var q = contactsQuery.toLowerCase().trim();
        var filtered = [];
        for (var i = 0; i < contacts.length; i++) {
            var c = contacts[i];
            var speedKey = findSpeedDialForNumber(c.primaryPhone);
            if (activeContactFilter === "starred" && !c.starred) continue;
            if (activeContactFilter === "speed" && !speedKey) continue;
            if (q) {
                var hay = ((c.displayName || "") + " " + (c.primaryPhone || "")).toLowerCase();
                if (hay.indexOf(q) === -1) continue;
            }
            filtered.push(c);
        }

        $("contactsShowing").textContent = filtered.length + " shown";

        if (filtered.length === 0) {
            var empty = document.createElement("div");
            empty.className = "empty-state-box";
            empty.innerHTML = '<div class="empty-glyph">◌</div><div class="empty-title">' +
                (q || activeContactFilter !== "all" ? "No matching contacts." : "No contacts with phone numbers found.") +
                "</div>";
            box.appendChild(empty);
            return;
        }

        for (var j = 0; j < filtered.length; j++) {
            (function (c) {
                var speedKey = findSpeedDialForNumber(c.primaryPhone);
                var row = document.createElement("div");
                row.className = "list-row";

                var avatar = document.createElement("div");
                avatar.className = "row-badge-icon" + (c.starred ? " starred" : "");
                avatar.textContent = (c.displayName || "?").charAt(0).toUpperCase();

                var meta = document.createElement("div");
                meta.className = "row-meta";
                var title = document.createElement("div");
                title.className = "row-title";
                title.textContent = c.displayName || c.primaryPhone;
                var sub = document.createElement("div");
                sub.className = "row-sub";
                sub.textContent = c.primaryPhone + (c.phones && c.phones.length > 1 ? " (+" + (c.phones.length - 1) + ")" : "");
                meta.appendChild(title);
                meta.appendChild(sub);

                var acts = document.createElement("div");
                acts.className = "row-actions";
                if (speedKey) {
                    var sdPill = document.createElement("span");
                    sdPill.className = "speed-badge-pill";
                    sdPill.textContent = "#" + speedKey;
                    acts.appendChild(sdPill);
                }
                var sdBtn = document.createElement("button");
                sdBtn.type = "button";
                sdBtn.className = "mini-action-btn";
                sdBtn.textContent = "⚡";
                sdBtn.title = "Assign Speed Dial";
                sdBtn.addEventListener("click", function (ev) {
                    ev.stopPropagation();
                    openSpeedModal(c.primaryPhone, c.displayName);
                });
                acts.appendChild(sdBtn);

                var dialBtn = document.createElement("button");
                dialBtn.type = "button";
                dialBtn.className = "mini-action-btn dial-btn";
                dialBtn.textContent = "☎";
                dialBtn.title = "Call " + c.primaryPhone;
                dialBtn.addEventListener("click", function (ev) {
                    ev.stopPropagation();
                    placeDialCall(c.primaryPhone);
                });
                acts.appendChild(dialBtn);

                row.appendChild(avatar);
                row.appendChild(meta);
                row.appendChild(acts);
                row.addEventListener("click", function () {
                    openContactDetail(c);
                });
                box.appendChild(row);
            })(filtered[j]);
        }
    }

    function openCallDetail(call) {
        activeDetail = {
            kind: "call",
            id: call.id,
            number: call.number || "",
            name: call.name || ""
        };
        var metaInfo = callTypeMeta(call.type);
        $("detailAvatar").textContent = (call.name || call.number || "?").charAt(0).toUpperCase();
        $("detailTitle").textContent = call.name || call.number || "Unknown Caller";
        $("detailSub").textContent = metaInfo.label + (call.date ? " · " + formatCallTime(call.date) : "");

        var body = $("detailBody");
        while (body.firstChild) body.removeChild(body.firstChild);

        var items = [
            { lbl: "Number", val: call.number || "Private / Unknown" },
            { lbl: "Duration", val: formatDuration(call.duration) },
            { lbl: "Type", val: metaInfo.label + (call.numberLabel ? " · " + call.numberLabel : "") }
        ];
        for (var i = 0; i < items.length; i++) {
            var item = document.createElement("div");
            item.className = "detail-item";
            item.innerHTML = '<div class="detail-item-info"><div class="detail-item-lbl">' + escapeHtml(items[i].lbl) +
                '</div><div class="detail-item-val">' + escapeHtml(items[i].val) + "</div></div>";
            if (i === 0 && !call.name && call.number) {
                var addBtn = document.createElement("button");
                addBtn.type = "button";
                addBtn.className = "mini-action-btn dial-btn";
                addBtn.textContent = "+ Save";
                addBtn.addEventListener("click", function () {
                    if (window.AndroidPhone) AndroidPhone.addContact(call.number, "");
                });
                item.appendChild(addBtn);
            }
            body.appendChild(item);
        }

        $("btnDetailExtra").textContent = "Delete";
        $("btnDetailExtra").className = "btn-danger-mini";
        openModal("detailModal");
    }

    function openContactDetail(c) {
        activeDetail = {
            kind: "contact",
            number: c.primaryPhone || "",
            name: c.displayName || ""
        };
        $("detailAvatar").textContent = (c.displayName || "?").charAt(0).toUpperCase();
        $("detailTitle").textContent = c.displayName || "Contact";
        $("detailSub").textContent = c.starred ? "★ Favorite Contact" : "On Device";

        var body = $("detailBody");
        while (body.firstChild) body.removeChild(body.firstChild);

        var phones = c.phones || [];
        for (var i = 0; i < phones.length; i++) {
            (function (p) {
                var item = document.createElement("div");
                item.className = "detail-item";
                item.innerHTML = '<div class="detail-item-info"><div class="detail-item-lbl">' + escapeHtml(p.label || "Phone") +
                    '</div><div class="detail-item-val">' + escapeHtml(p.number) + "</div></div>";
                var dial = document.createElement("button");
                dial.type = "button";
                dial.className = "mini-action-btn dial-btn";
                dial.textContent = "☎";
                dial.addEventListener("click", function () {
                    closeModal("detailModal");
                    placeDialCall(p.number);
                });
                item.appendChild(dial);
                body.appendChild(item);
            })(phones[i]);
        }

        $("btnDetailExtra").textContent = "Speed Dial";
        $("btnDetailExtra").className = "btn-modal-cancel";
        openModal("detailModal");
    }

    function openSpeedModal(number, name) {
        speedTarget = { number: number, name: name || number };
        $("speedTargetInfo").textContent = "Choose key 2–9 to hold on Keypad to call " + speedTarget.name + " (" + speedTarget.number + ").";
        renderSpeedSlots();
        openModal("speedModal");
    }

    function renderSpeedSlots() {
        var grid = $("speedSlotGrid");
        while (grid.firstChild) grid.removeChild(grid.firstChild);
        var sd = snapshot.speedDials || {};
        for (var k = 2; k <= 9; k++) {
            (function (key) {
                var cur = sd[String(key)];
                var btn = document.createElement("button");
                btn.type = "button";
                btn.className = "speed-slot-btn" + (cur ? " assigned" : "");
                btn.innerHTML = '<span class="speed-slot-key">Hold ' + key + "</span>" +
                    '<span class="speed-slot-val">' + escapeHtml(cur ? (cur.name || cur.number) : "Empty") + "</span>";
                btn.addEventListener("click", function () {
                    if (!window.AndroidPhone || !speedTarget) return;
                    if (cur && digitsOnly(cur.number) === digitsOnly(speedTarget.number)) {
                        AndroidPhone.setSpeedDial(key, "", "");
                        showToast("Cleared Speed Dial #" + key + ".");
                    } else {
                        AndroidPhone.setSpeedDial(key, speedTarget.number, speedTarget.name);
                        showToast("Assigned Speed Dial #" + key + ".");
                    }
                    refreshPhone();
                    renderSpeedSlots();
                });
                grid.appendChild(btn);
            })(k);
        }
    }

    function renderSimButton() {
        var sims = snapshot.sims || [];
        var simBtn = $("btnSimCycle");
        if (sims.length <= 1) {
            simBtn.style.display = "none";
            $("btnCallLabel").textContent = sims.length === 1 && sims[0].label ? "Call · " + sims[0].label : "Call";
            return;
        }
        simBtn.style.display = "inline-block";
        var found = null;
        for (var i = 0; i < sims.length; i++) {
            if (sims[i].slot === snapshot.selectedSimSlot) {
                found = sims[i];
                break;
            }
        }
        if (found) {
            simBtn.textContent = found.label;
            $("btnCallLabel").textContent = "Call · " + found.label;
        } else {
            simBtn.textContent = "Auto SIM";
            $("btnCallLabel").textContent = "Call";
        }
    }

    function renderSnapshot(data) {
        snapshot = data || snapshot;
        var missed = Number(snapshot.missedCount || 0);
        var totalContacts = Number(snapshot.totalContacts || 0);

        $("chipMissed").textContent = missed + " Missed";
        $("chipContacts").textContent = totalContacts + " Contacts";

        var badge = $("tabMissedBadge");
        if (missed > 0) {
            badge.textContent = String(missed);
            badge.style.display = "inline-block";
        } else {
            badge.style.display = "none";
        }

        var dtmfBtn = $("btnDtmfSound");
        dtmfBtn.textContent = snapshot.dtmfSound ? "Tone On" : "Tone Off";
        dtmfBtn.className = "header-chip-btn" + (snapshot.dtmfSound ? "" : " off");

        var hasCore = snapshot.hasCallLogRead && snapshot.hasContactsRead && snapshot.hasCallPhone;
        if (!hasCore) {
            $("stateIndicator").textContent = "ACCESS";
            $("stateIndicator").className = "state-pill state-warn";
            $("heroTitle").textContent = "Permissions Needed";
            $("btnGrantPerm").style.display = "inline-block";
        } else {
            $("stateIndicator").textContent = snapshot.isDefaultDialer ? "DEFAULT" : "READY";
            $("stateIndicator").className = "state-pill state-on";
            $("heroTitle").textContent = snapshot.isDefaultDialer ? "Default Phone App" : "Dialer Ready";
            $("btnGrantPerm").style.display = "none";
        }

        var defBtn = $("btnDefaultDialer");
        if (snapshot.sdkInt < 23) {
            defBtn.style.display = "none";
        } else {
            defBtn.style.display = "inline-block";
            defBtn.textContent = snapshot.isDefaultDialer ? "Default ✓" : "Set Default";
            defBtn.className = "btn-grant-mini" + (snapshot.isDefaultDialer ? " is-default" : "");
        }

        renderSimButton();
        renderT9Matches();
        renderRecents();
        renderContacts();
        renderInCall(snapshot.activeCall);
    }

    function renderInCall(call) {
        var modal = $("inCallModal");
        window.clearInterval(callTimerInterval);
        if (!call) {
            modal.style.display = "none";
            dtmfPadVisible = false;
            $("inCallDtmfPad").style.display = "none";
            return;
        }
        modal.style.display = "flex";
        var displayName = call.name || call.number || "Unknown";
        $("inCallAvatar").textContent = displayName.charAt(0).toUpperCase();
        $("inCallName").textContent = displayName;
        $("inCallNumber").textContent = call.name && call.number ? call.number : "";
        $("inCallStatePill").textContent = call.stateLabel || "Call";

        var isRinging = call.state === 2;
        $("inCallBottomRinging").style.display = isRinging ? "flex" : "none";
        $("inCallBottomActive").style.display = isRinging ? "none" : "flex";
        $("inCallControlsActive").style.display = isRinging ? "none" : "grid";

        $("btnCallMute").className = "call-ctrl-btn" + (call.muted ? " active" : "");
        $("btnCallSpeaker").className = "call-ctrl-btn" + (call.speaker ? " active" : "");
        $("btnCallHold").className = "call-ctrl-btn" + (call.state === 3 ? " active" : "");

        function tick() {
            if (call.connectTime && call.connectTime > 0 && call.state === 4) {
                var secs = Math.max(0, Math.floor((Date.now() - call.connectTime) / 1000));
                var mm = Math.floor(secs / 60);
                var ss = secs % 60;
                $("inCallTimer").textContent = (mm < 10 ? "0" : "") + mm + ":" + (ss < 10 ? "0" : "") + ss;
            } else {
                $("inCallTimer").textContent = call.stateLabel || "";
            }
        }
        tick();
        if (call.state === 4) {
            callTimerInterval = window.setInterval(tick, 1000);
        }
    }

    function refreshPhone() {
        if (!window.AndroidPhone) return;
        try {
            renderSnapshot(JSON.parse(AndroidPhone.getSnapshot()));
        } catch (ignored) {}
    }

    function updateCryptoDisplay() {
        var key = $("selectCryptoCoin").value;
        var info = SUPPORT[key] || SUPPORT.btc;
        $("cryptoBadge").textContent = info.label;
        $("cryptoAddressDisplay").textContent = info.address;
    }

    function bindKeypad() {
        var keys = document.querySelectorAll(".key-btn");
        for (var i = 0; i < keys.length; i++) {
            (function (btn) {
                var digit = btn.getAttribute("data-digit");
                var pressTimer = 0;
                var longFired = false;
                var touchUsed = false;

                function startPress() {
                    longFired = false;
                    window.clearTimeout(pressTimer);
                    if (digit === "0" || (digit >= "1" && digit <= "9")) {
                        pressTimer = window.setTimeout(function () {
                            longFired = true;
                            if (digit === "0") {
                                appendDigit("+");
                            } else if (digit === "1") {
                                if (window.AndroidPhone) AndroidPhone.openVoicemail();
                            } else {
                                var entry = (snapshot.speedDials || {})[digit];
                                if (entry && entry.number) {
                                    setDialValue(entry.number);
                                    placeDialCall(entry.number);
                                } else {
                                    showToast("Speed Dial #" + digit + " is empty. Assign it in Contacts.");
                                }
                            }
                        }, 520);
                    }
                }

                function cancelPress() {
                    window.clearTimeout(pressTimer);
                }

                btn.addEventListener("touchstart", function () {
                    touchUsed = true;
                    startPress();
                }, { passive: true });
                btn.addEventListener("touchend", cancelPress);
                btn.addEventListener("touchcancel", cancelPress);
                btn.addEventListener("mousedown", function () {
                    if (!touchUsed) startPress();
                });
                btn.addEventListener("mouseup", cancelPress);
                btn.addEventListener("mouseleave", cancelPress);
                btn.addEventListener("click", function () {
                    if (longFired) {
                        longFired = false;
                        return;
                    }
                    appendDigit(digit);
                });
            })(keys[i]);
        }

        var bsTimer = 0;
        var bsLong = false;
        var bsTouch = false;
        function startBs() {
            bsLong = false;
            window.clearTimeout(bsTimer);
            bsTimer = window.setTimeout(function () {
                bsLong = true;
                setDialValue("");
            }, 480);
        }
        function endBs() {
            window.clearTimeout(bsTimer);
        }
        $("btnBackspace").addEventListener("touchstart", function () {
            bsTouch = true;
            startBs();
        }, { passive: true });
        $("btnBackspace").addEventListener("touchend", endBs);
        $("btnBackspace").addEventListener("touchcancel", endBs);
        $("btnBackspace").addEventListener("mousedown", function () {
            if (!bsTouch) startBs();
        });
        $("btnBackspace").addEventListener("mouseup", endBs);
        $("btnBackspace").addEventListener("mouseleave", endBs);
        $("btnBackspace").addEventListener("click", function () {
            if (bsLong) {
                bsLong = false;
                return;
            }
            if (dialValue.length > 0) {
                setDialValue(dialValue.slice(0, -1));
            }
        });
    }

    function bindEvents() {
        bindKeypad();

        var tabBtns = document.querySelectorAll(".tab-btn");
        for (var i = 0; i < tabBtns.length; i++) {
            tabBtns[i].addEventListener("click", function () {
                switchTab(this.getAttribute("data-tab"));
            });
        }

        $("btnDtmfSound").addEventListener("click", function () {
            snapshot.dtmfSound = !snapshot.dtmfSound;
            if (window.AndroidPhone) AndroidPhone.setDtmfSound(snapshot.dtmfSound);
            renderSnapshot(snapshot);
            showToast(snapshot.dtmfSound ? "Dialpad tone enabled." : "Dialpad tone muted.");
        });

        $("btnGrantPerm").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.requestPermissions();
        });
        $("btnDefaultDialer").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.requestDefaultDialer();
        });
        $("btnSimCycle").addEventListener("click", function () {
            var sims = snapshot.sims || [];
            if (sims.length <= 1) return;
            var slots = [-1];
            for (var s = 0; s < sims.length; s++) slots.push(sims[s].slot);
            var idx = slots.indexOf(snapshot.selectedSimSlot);
            var nextSlot = slots[(idx + 1) % slots.length];
            snapshot.selectedSimSlot = nextSlot;
            if (window.AndroidPhone) AndroidPhone.setSelectedSimSlot(nextSlot);
            renderSimButton();
        });

        $("btnPlaceCall").addEventListener("click", function () {
            placeDialCall(dialValue);
        });
        $("btnPasteOrSave").addEventListener("click", function () {
            if (!window.AndroidPhone) return;
            if (dialValue) {
                AndroidPhone.addContact(dialValue, "");
            } else {
                var clip = AndroidPhone.readClipboard();
                var cleaned = digitsOnly(clip);
                if (cleaned) {
                    setDialValue(cleaned);
                } else {
                    showToast("No phone number in clipboard.");
                }
            }
        });
        $("btnDialSms").addEventListener("click", function () {
            if (!dialValue) {
                showToast("Enter a number first.");
                return;
            }
            if (window.AndroidPhone) AndroidPhone.sendSms(dialValue);
        });

        /* Recents controls */
        var callFilters = document.querySelectorAll("[data-call-filter]");
        for (var cf = 0; cf < callFilters.length; cf++) {
            callFilters[cf].addEventListener("click", function () {
                activeCallFilter = this.getAttribute("data-call-filter");
                for (var k = 0; k < callFilters.length; k++) {
                    callFilters[k].className = "filter-chip" + (callFilters[k] === this ? " active" : "");
                }
                renderRecents();
            });
        }
        $("recentsSearch").addEventListener("input", function () {
            recentsQuery = this.value || "";
            $("btnClearRecentsSearch").style.display = recentsQuery ? "inline-block" : "none";
            renderRecents();
        });
        $("btnClearRecentsSearch").addEventListener("click", function () {
            $("recentsSearch").value = "";
            recentsQuery = "";
            this.style.display = "none";
            renderRecents();
        });
        $("btnClearCallLog").addEventListener("click", function () {
            if (!snapshot.hasCallLogWrite) {
                if (window.AndroidPhone) AndroidPhone.requestPermissions();
                return;
            }
            $("confirmTitle").textContent = "Clear Call History";
            $("confirmMessage").textContent = "Remove all recent calls from this device?";
            confirmCallback = function () {
                if (window.AndroidPhone) {
                    var res = AndroidPhone.clearCallLog();
                    if (res >= 0) {
                        refreshPhone();
                        showToast("Call history cleared.");
                    }
                }
            };
            openModal("confirmModal");
        });

        /* Contacts controls */
        var cFilters = document.querySelectorAll("[data-cfilter]");
        for (var ck = 0; ck < cFilters.length; ck++) {
            cFilters[ck].addEventListener("click", function () {
                activeContactFilter = this.getAttribute("data-cfilter");
                for (var k = 0; k < cFilters.length; k++) {
                    cFilters[k].className = "cfilter-chip" + (cFilters[k] === this ? " active" : "");
                }
                renderContacts();
            });
        }
        $("contactsSearch").addEventListener("input", function () {
            contactsQuery = this.value || "";
            $("btnClearContactsSearch").style.display = contactsQuery ? "inline-block" : "none";
            renderContacts();
        });
        $("btnClearContactsSearch").addEventListener("click", function () {
            $("contactsSearch").value = "";
            contactsQuery = "";
            this.style.display = "none";
            renderContacts();
        });
        $("btnNewContact").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.addContact(dialValue, "");
        });

        /* Detail modal */
        $("btnDetailCall").addEventListener("click", function () {
            if (activeDetail && activeDetail.number) {
                closeModal("detailModal");
                placeDialCall(activeDetail.number);
            }
        });
        $("btnDetailSms").addEventListener("click", function () {
            if (activeDetail && activeDetail.number && window.AndroidPhone) {
                AndroidPhone.sendSms(activeDetail.number);
            }
        });
        $("btnDetailCopy").addEventListener("click", function () {
            if (activeDetail && activeDetail.number && window.AndroidPhone) {
                AndroidPhone.copyText(activeDetail.number);
                showToast("Number copied.");
            }
        });
        $("btnDetailExtra").addEventListener("click", function () {
            if (!activeDetail || !window.AndroidPhone) return;
            if (activeDetail.kind === "call") {
                if (AndroidPhone.deleteCallEntry(activeDetail.id)) {
                    closeModal("detailModal");
                    refreshPhone();
                    showToast("Call entry deleted.");
                }
            } else {
                closeModal("detailModal");
                openSpeedModal(activeDetail.number, activeDetail.name);
            }
        });

        /* Confirm modal */
        $("btnConfirmOk").addEventListener("click", function () {
            closeModal("confirmModal");
            if (confirmCallback) confirmCallback();
            confirmCallback = null;
        });

        /* Bottom options */
        $("btnTheme").addEventListener("click", function () { openModal("themeModal"); });
        $("btnAbout").addEventListener("click", function () {
            updateCryptoDisplay();
            openModal("aboutModal");
        });
        $("btnRefresh").addEventListener("click", function () {
            var btn = $("btnRefresh");
            btn.className = "bottom-opt-btn syncing";
            refreshPhone();
            showToast("Phone refreshed.");
            window.setTimeout(function () { btn.className = "bottom-opt-btn"; }, 650);
        });

        /* Theme HEX modal */
        $("themeHex").addEventListener("input", function () {
            var hex = validHex(this.value);
            $("themeError").textContent = hex ? "" : "Enter a valid HEX color, such as #3B82F6.";
            if (hex) $("themePreview").style.backgroundColor = hex;
        });
        $("btnThemeApply").addEventListener("click", function () {
            if (!applyTheme($("themeHex").value, true)) {
                $("themeError").textContent = "Enter a valid HEX color, such as #3B82F6.";
                return;
            }
            closeModal("themeModal");
            showToast("Theme color saved.");
        });
        $("btnThemeReset").addEventListener("click", function () {
            applyTheme(DEFAULT_THEME, true);
            $("themeError").textContent = "";
            showToast("Default color restored.");
        });

        /* About & Support */
        $("selectCryptoCoin").addEventListener("change", updateCryptoDisplay);
        $("btnCopyCryptoAddress").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.copyText($("cryptoAddressDisplay").textContent);
            showToast("Support address copied.");
        });
        $("btnVisitRepo").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.openRepository();
        });

        /* In-Call Controls */
        $("btnCallAnswer").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.inCallAction("answer", "");
        });
        $("btnCallDecline").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.inCallAction("reject", "");
        });
        $("btnCallHangup").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.inCallAction("hangup", "");
        });
        $("btnCallMute").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.inCallAction("mute", "");
        });
        $("btnCallSpeaker").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.inCallAction("speaker", "");
        });
        $("btnCallHold").addEventListener("click", function () {
            if (window.AndroidPhone) AndroidPhone.inCallAction("hold", "");
        });
        $("btnCallKeypad").addEventListener("click", function () {
            dtmfPadVisible = !dtmfPadVisible;
            $("inCallDtmfPad").style.display = dtmfPadVisible ? "grid" : "none";
            $("btnCallKeypad").className = "call-ctrl-btn" + (dtmfPadVisible ? " active" : "");
        });
        var dtmfKeys = document.querySelectorAll(".dtmf-key");
        for (var d = 0; d < dtmfKeys.length; d++) {
            dtmfKeys[d].addEventListener("click", function () {
                if (window.AndroidPhone) AndroidPhone.inCallAction("dtmf", this.getAttribute("data-dtmf"));
            });
        }

        /* Modal Close */
        var closeBtns = document.querySelectorAll("[data-close]");
        for (var c = 0; c < closeBtns.length; c++) {
            closeBtns[c].addEventListener("click", function () {
                closeModal(this.getAttribute("data-close"));
            });
        }
        var overlays = document.querySelectorAll(".modal-overlay");
        for (var o = 0; o < overlays.length; o++) {
            overlays[o].addEventListener("click", function (ev) {
                if (ev.target === this && this.id !== "inCallModal") {
                    this.style.display = "none";
                }
            });
        }
        document.addEventListener("keydown", function (ev) {
            if (ev.key === "Escape") closeAllModals();
        });
    }

    window.refreshPhone = refreshPhone;
    window.setExternalNumber = function (num) {
        if (num) {
            setDialValue(num);
            switchTab("tab-keypad");
        }
    };
    window.onNativeCallChanged = function (callObj) {
        snapshot.activeCall = callObj || null;
        renderInCall(snapshot.activeCall);
    };
    window.nativeReady = function (nativeTheme) {
        bindEvents();
        var savedTheme = nativeTheme || DEFAULT_THEME;
        try { savedTheme = localStorage.getItem("uniqueSelectPhone.theme") || savedTheme; } catch (ignored) {}
        applyTheme(savedTheme, false);
        updateCryptoDisplay();
        refreshPhone();
    };
})();
