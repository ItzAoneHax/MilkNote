(() => {
    if (!document.head || document.getElementById("milknote-touch-gestures")) return;

    const style = document.createElement("style");
    style.id = "milknote-touch-gestures";
    style.textContent = `
        #bilibili-player .bpx-player-video-area {
            touch-action: pan-y;
        }
        #bilibili-player .milknote-touch-indicator {
            position: absolute;
            top: 12px;
            left: 50%;
            transform: translateX(-50%);
            z-index: 30;
            border-radius: 8px;
            padding: 6px 12px;
            color: white;
            background: rgba(0, 0, 0, 0.74);
            font: 600 14px/20px system-ui, sans-serif;
            font-variant-numeric: tabular-nums;
            white-space: nowrap;
            pointer-events: none;
        }
    `;
    document.head.appendChild(style);

    const doubleTapMs = 300;
    const doubleTapDistance = 32;
    const holdMs = 450;
    const dragThreshold = 12;
    const excludedTargets = [
        ".bpx-player-control-bottom",
        ".bpx-player-control-top",
        ".bpx-player-progress-wrap",
        ".bpx-player-ctrl-btn",
        ".bpx-player-sending-area",
        ".bpx-player-dialog-area",
        ".bpx-player-context-area",
        ".bpx-player-toast-wrap",
        ".bpx-player-ending-panel",
        ".bpx-player-state-wrap",
        "a", "button", "input", "textarea", "select", "[contenteditable]", "[role=button]", "[role=slider]",
    ].join(",");

    let gesture = null;
    let lastTap = null;
    let holdTimer = 0;

    function videoArea(target) {
        if (!(target instanceof Element) || target.closest(excludedTargets)) return null;
        return target.closest("#bilibili-player .bpx-player-video-area");
    }

    function consume(event) {
        if (event.cancelable) event.preventDefault();
        event.stopImmediatePropagation();
    }

    function showControls({area}, event) {
        // Send motion to the desktop player's own visibility and auto-hide handler.
        area.dispatchEvent(new MouseEvent("mousemove", {
            bubbles: true,
            clientX: event.clientX,
            clientY: event.clientY,
        }));
    }

    function timeLabel(seconds) {
        const wholeSeconds = Math.floor(seconds);
        const hours = Math.floor(wholeSeconds / 3600);
        const minutes = Math.floor(wholeSeconds / 60) % 60;
        const remainder = String(wholeSeconds % 60).padStart(2, "0");
        return hours ? `${hours}:${String(minutes).padStart(2, "0")}:${remainder}`
            : `${minutes}:${remainder}`;
    }

    function showIndicator(current, label) {
        if (!current.indicator) {
            const indicator = document.createElement("div");
            indicator.className = "milknote-touch-indicator";
            indicator.setAttribute("aria-hidden", "true");
            current.area.appendChild(indicator);
            current.indicator = indicator;
        }
        if (current.indicator.textContent !== label) current.indicator.textContent = label;
    }

    function seekTimeAt(current, clientX) {
        const offset = (clientX - current.x) / current.width * current.seekSpan;
        return Math.min(current.duration, Math.max(0, current.startTime + offset));
    }

    function isCurrentVideo({area, video}) {
        return video.isConnected && area.querySelector("video") === video;
    }

    function finish() {
        clearTimeout(holdTimer);
        holdTimer = 0;
        const current = gesture;
        gesture = null;
        if (current?.previousRate != null && current.video.playbackRate === 2) {
            current.video.playbackRate = current.previousRate;
        }
        current?.indicator?.remove();
        return current;
    }

    function cancel() {
        lastTap = null;
        finish();
    }

    document.addEventListener("pointerdown", event => {
        if (event.pointerType !== "touch") return;
        if (!event.isPrimary) {
            if (gesture) cancel();
            return;
        }
        const area = videoArea(event.target);
        const video = area?.querySelector("video");
        if (!video || video.readyState < HTMLMediaElement.HAVE_METADATA) {
            lastTap = null;
            return;
        }
        finish();
        consume(event);
        const duration = video.duration;
        const current = {
            id: event.pointerId,
            area,
            video,
            x: event.clientX,
            y: event.clientY,
            width: Math.max(1, area.getBoundingClientRect().width),
            duration,
            startTime: video.currentTime,
            seekSpan: Number.isFinite(duration) ? Math.min(duration, 60) : 0,
            mode: "tap",
        };
        gesture = current;
        holdTimer = setTimeout(() => {
            if (gesture !== current || !isCurrentVideo(current)) return;
            current.mode = "hold";
            lastTap = null;
            if (!video.paused && !video.ended) {
                current.previousRate = video.playbackRate;
                video.playbackRate = 2;
                showIndicator(current, "2×");
            }
        }, holdMs);
    }, true);

    document.addEventListener("pointermove", event => {
        const current = gesture;
        if (!current || event.pointerId !== current.id) return;
        consume(event);
        if (current.mode === "tap") {
            const dx = Math.abs(event.clientX - current.x);
            const dy = Math.abs(event.clientY - current.y);
            if (Math.max(dx, dy) < dragThreshold) return;
            clearTimeout(holdTimer);
            lastTap = null;
            current.mode = dx > dy * 1.25 && current.seekSpan > 0 ? "seek" : "cancelled";
        }
        if (current.mode === "seek") {
            showIndicator(current, `${timeLabel(seekTimeAt(current, event.clientX))} / ${timeLabel(current.duration)}`);
        }
    }, true);

    document.addEventListener("pointerup", event => {
        if (!gesture || event.pointerId !== gesture.id) return;
        consume(event);
        const current = finish();
        if (!isCurrentVideo(current)) {
            lastTap = null;
            return;
        }
        if (current.mode === "seek") {
            current.video.currentTime = seekTimeAt(current, event.clientX);
            showControls(current, event);
            return;
        }
        if (current.mode !== "tap") return;
        const now = performance.now();
        if (lastTap?.video === current.video && now - lastTap.time <= doubleTapMs &&
            Math.hypot(event.clientX - lastTap.x, event.clientY - lastTap.y) <= doubleTapDistance
        ) {
            lastTap = null;
            current.area.querySelector(".bpx-player-ctrl-play")?.click();
        } else {
            lastTap = {video: current.video, time: now, x: event.clientX, y: event.clientY};
        }
        showControls(current, event);
    }, true);

    for (const type of ["pointercancel", "lostpointercapture"]) {
        document.addEventListener(type, event => {
            if (gesture?.id === event.pointerId) cancel();
        }, true);
    }
    for (const type of ["click", "dblclick", "contextmenu"]) {
        document.addEventListener(type, event => {
            if ((event.pointerType === "touch" || event.sourceCapabilities?.firesTouchEvents) &&
                videoArea(event.target)
            ) consume(event);
        }, true);
    }
    window.addEventListener("blur", cancel);
    window.addEventListener("pagehide", cancel);
    window.addEventListener("milknote-player-hidden", cancel);
    document.addEventListener("visibilitychange", () => {
        if (document.hidden) cancel();
    });
})();
