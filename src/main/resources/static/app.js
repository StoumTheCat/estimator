const { createApp } = Vue;

const nicknameCookie = "estimator.nickname";
const roomCookie = "estimator.roomName";
const preferencesMaxAge = 60 * 60 * 24 * 365;

function readPreference(key) {
    const prefix = `${key}=`;
    const cookie = document.cookie.split(";").map(value => value.trim())
        .find(value => value.startsWith(prefix));
    if (!cookie) {
        return "";
    }
    try {
        return decodeURIComponent(cookie.slice(prefix.length));
    } catch (_) {
        return "";
    }
}

function savePreference(key, value) {
    const secure = window.location.protocol === "https:" ? "; Secure" : "";
    document.cookie = `${key}=${encodeURIComponent(value)}; Max-Age=${preferencesMaxAge}; Path=/; SameSite=Lax${secure}`;
}

createApp({
    data() {
        return {
            login: {
                nickname: readPreference(nicknameCookie),
                roomId: readPreference(roomCookie) || "default"
            },
            session: {
                participantId: null
            },
            state: {
                roomId: "default",
                scale: ["1", "2", "3", "5", "8", "13", "21", "?", "☕"],
                hostParticipantId: null,
                revealed: false,
                activeTask: null,
                tasks: [],
                participants: [],
                votes: {},
                histogram: {},
                results: []
            },
            newTask: {
                title: "",
                description: ""
            },
            finalValue: "",
            selectedVoteLocal: null,
            stompClient: null,
            pingTimer: null,
            error: null
        };
    },
    computed: {
        currentRoom() {
            return this.slugifyRoom(this.login.roomId || "default");
        },
        activeRoom() {
            if (this.session.participantId && this.state.roomId) {
                return this.state.roomId;
            }
            return this.currentRoom;
        },
        roomLink() {
            return `${window.location.origin}/?room=${encodeURIComponent(this.activeRoom)}`;
        },
        me() {
            return this.state.participants.find(p => p.participantId === this.session.participantId);
        },
        isHost() {
            return this.state.hostParticipantId === this.session.participantId;
        },
        myVote() {
            if (this.state.revealed) {
                return this.state.votes[this.session.participantId] || null;
            }
            return this.selectedVoteLocal;
        },
        histogramEntries() {
            const histogram = this.state.histogram;
            const totalVotes = Object.values(histogram).reduce((sum, count) => sum + count, 0);
            return this.state.scale.map(value => ({
                value,
                percent: totalVotes > 0 ? Math.round(((histogram[value] || 0) / totalVotes) * 100) : 0
            }));
        }
    },
    methods: {
        slugifyRoom(value) {
            const normalized = (value || "default")
                .toLowerCase()
                .trim()
                .replace(/[^a-z0-9]+/g, "-")
                .replace(/^-+|-+$/g, "");
            return (normalized || "default").slice(0, 64);
        },
        async api(path, method = "GET", body = null) {
            const response = await fetch(`/api/rooms/${encodeURIComponent(this.activeRoom)}${path}`, {
                method,
                headers: body ? { "Content-Type": "application/json" } : {},
                body: body ? JSON.stringify(body) : null
            });
            if (!response.ok) {
                let message = `HTTP ${response.status}`;
                try {
                    const data = await response.json();
                    if (data.message) message = data.message;
                } catch (_) {
                }
                throw new Error(message);
            }
            return response.status === 204 ? null : response.json();
        },
        applyState(state) {
            const taskChanged = this.state.activeTask?.taskId !== state.activeTask?.taskId;
            const me = state.participants.find(p => p.participantId === this.session.participantId);
            if (taskChanged || !me?.voted) {
                this.selectedVoteLocal = null;
            }
            this.state = state;
            if (state.roomId) {
                this.login.roomId = state.roomId;
                this.updateRoomQuery(state.roomId);
            }
            if (!this.state.revealed) {
                this.finalValue = "";
            }
        },
        updateRoomQuery(roomId) {
            const url = new URL(window.location.href);
            url.searchParams.set("room", roomId);
            window.history.replaceState({}, "", url);
        },
        async joinRoom() {
            try {
                this.error = null;
                this.login.roomId = this.slugifyRoom(this.login.roomId);
                const result = await this.api("/join", "POST", { nickname: this.login.nickname });
                this.session.participantId = result.participantId;
                this.applyState(result.state);
                savePreference(nicknameCookie, this.login.nickname);
                savePreference(roomCookie, result.state.roomId);
                this.connectWs();
                this.startPing();
            } catch (e) {
                alert(`Не удалось войти: ${e.message}`);
            }
        },
        async leaveRoom() {
            if (!this.session.participantId) return;
            try {
                await this.api("/leave", "POST", { participantId: this.session.participantId });
            } catch (_) {
            }
            this.disconnectWs();
            this.stopPing();
            this.session.participantId = null;
            this.state.participants = [];
            this.selectedVoteLocal = null;
        },
        async claimHost() {
            await this.safeAction(async () => {
                const state = await this.api("/host/claim", "POST", { participantId: this.session.participantId });
                this.applyState(state);
            });
        },
        async addTask() {
            await this.safeAction(async () => {
                const state = await this.api("/tasks", "POST", {
                    participantId: this.session.participantId,
                    title: this.newTask.title,
                    description: this.newTask.description
                });
                this.newTask.title = "";
                this.newTask.description = "";
                this.applyState(state);
            });
        },
        async activateTask(taskId) {
            await this.safeAction(async () => {
                const state = await this.api("/tasks/activate", "POST", {
                    participantId: this.session.participantId,
                    taskId
                });
                this.applyState(state);
            });
        },
        async vote(value) {
            await this.safeAction(async () => {
                const state = await this.api("/vote", "POST", {
                    participantId: this.session.participantId,
                    value
                });
                this.applyState(state);
                this.selectedVoteLocal = value;
            });
        },
        async reveal() {
            await this.safeAction(async () => {
                const state = await this.api("/reveal", "POST", { participantId: this.session.participantId });
                this.applyState(state);
            });
        },
        async resetRound() {
            await this.safeAction(async () => {
                const state = await this.api("/reset", "POST", { participantId: this.session.participantId });
                this.applyState(state);
            });
        },
        async finalizeRound() {
            await this.safeAction(async () => {
                const state = await this.api("/round/finalize", "POST", {
                    participantId: this.session.participantId,
                    finalValue: this.finalValue
                });
                this.finalValue = "";
                this.applyState(state);
            });
        },
        connectWs() {
            this.disconnectWs();
            const socket = new SockJS('/ws');
            this.stompClient = new StompJs.Client({
                webSocketFactory: () => socket,
                reconnectDelay: 2000,
                onConnect: () => {
                    this.stompClient.subscribe(`/topic/rooms/${this.activeRoom}`, frame => {
                        const state = JSON.parse(frame.body);
                        this.applyState(state);
                    });
                }
            });
            this.stompClient.activate();
        },
        async copyRoomLink() {
            try {
                await navigator.clipboard.writeText(this.roomLink);
            } catch (_) {
                alert(this.roomLink);
            }
        },
        disconnectWs() {
            if (this.stompClient) {
                this.stompClient.deactivate();
                this.stompClient = null;
            }
        },
        startPing() {
            this.stopPing();
            this.pingTimer = setInterval(() => {
                if (!this.session.participantId) return;
                this.api("/ping", "POST", { participantId: this.session.participantId })
                    .then(state => this.applyState(state))
                    .catch(() => {});
            }, 15000);
        },
        stopPing() {
            if (this.pingTimer) {
                clearInterval(this.pingTimer);
                this.pingTimer = null;
            }
        },
        formatDate(iso) {
            return new Date(iso).toLocaleString();
        },
        async safeAction(fn) {
            try {
                await fn();
            } catch (e) {
                alert(e.message || "Ошибка");
            }
        }
    },
    mounted() {
        const fromQuery = new URLSearchParams(window.location.search).get("room");
        if (fromQuery) {
            this.login.roomId = this.slugifyRoom(fromQuery);
        }
        window.addEventListener("beforeunload", () => {
            if (this.session.participantId) {
                navigator.sendBeacon(
                    `/api/rooms/${encodeURIComponent(this.activeRoom)}/leave`,
                    new Blob([JSON.stringify({ participantId: this.session.participantId })], { type: "application/json" })
                );
            }
        });
    }
}).mount('#app');
