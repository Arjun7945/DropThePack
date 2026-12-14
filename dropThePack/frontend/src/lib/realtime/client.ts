import { Client, TickerStrategy, type IMessage, type StompSubscription } from "@stomp/stompjs";
import { config } from "@/lib/config";
import { freshAccessToken } from "@/lib/api/http";
import { reportClientError } from "@/lib/logging/client-logger";

export type RealtimeMessage = Record<string, unknown> & { type?: string };
type Handler = (message: RealtimeMessage) => void;
type ConnectionListener = (connected: boolean) => void;

interface Topic {
  handlers: Set<Handler>;
  sub: StompSubscription | null;
}

/**
 * One STOMP connection per tab, shared by every screen. Screens subscribe to destinations
 * (`/topic/shipments/{id}`, `/topic/board`, `/user/queue/notifications`); subscriptions survive reconnects.
 * The access token goes in the CONNECT frame and is refreshed before every (re)connect.
 */
class RealtimeClient {
  private static readonly REPORT_AFTER_FAILURES = 5;
  private client: Client | null = null;
  private failedAttempts = 0;
  private topics = new Map<string, Topic>();
  private listeners = new Set<ConnectionListener>();
  private connected = false;

  start() {
    if (this.client || typeof window === "undefined") return;
    const client = new Client({
      brokerURL: config.wsUrl,
      reconnectDelay: 3_000,
      heartbeatIncoming: 10_000,
      heartbeatOutgoing: 10_000,
      // browsers slow timers in background tabs to one a minute, so the server saw no heartbeat and hung up;
      // a worker's timer keeps running
      heartbeatStrategy: TickerStrategy.Worker,
      beforeConnect: async (c) => {
        // the server refuses a connection without a token, so wait for one (it may be restarting) until we are stopped
        let token = await freshAccessToken().catch(() => null);
        while (!token && this.client === c) {
          await new Promise((r) => setTimeout(r, 3_000));
          token = await freshAccessToken().catch(() => null);
        }
        c.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {};
      },
      onConnect: () => {
        this.failedAttempts = 0;
        this.setConnected(true);
        for (const [destination, topic] of this.topics) topic.sub = this.subscribeRaw(destination);
      },
      onWebSocketClose: () => {
        if (!this.connected) {
          this.failedAttempts += 1;
          // Report once per outage, after a few retries (3 s apart), not on every blip.
          if (this.failedAttempts === RealtimeClient.REPORT_AFTER_FAILURES) {
            reportClientError({
              kind: "realtime",
              level: "warn",
              message: `Live updates cannot connect to ${config.wsUrl} (${this.failedAttempts} attempts)`,
              status: 0,
            });
          }
        }
        this.setConnected(false);
        for (const topic of this.topics.values()) topic.sub = null;
      },
      onStompError: (frame) => {
        reportClientError({
          kind: "realtime",
          level: "warn",
          message: `Live updates refused: ${frame.headers.message ?? "STOMP error"}`,
        });
        this.setConnected(false);
      },
    });
    this.client = client;
    client.activate();
  }

  async stop() {
    const c = this.client;
    this.client = null;
    this.topics.forEach((t) => (t.sub = null));
    this.setConnected(false);
    if (c) await c.deactivate();
  }

  isConnected() {
    return this.connected;
  }

  onConnectionChange(listener: ConnectionListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  subscribe(destination: string, handler: Handler): () => void {
    let topic = this.topics.get(destination);
    if (!topic) {
      topic = { handlers: new Set(), sub: null };
      this.topics.set(destination, topic);
      if (this.client?.connected) topic.sub = this.subscribeRaw(destination);
    }
    topic.handlers.add(handler);
    return () => {
      const t = this.topics.get(destination);
      if (!t) return;
      t.handlers.delete(handler);
      if (t.handlers.size === 0) {
        try {
          t.sub?.unsubscribe();
        } catch {
          // connection already gone
        }
        this.topics.delete(destination);
      }
    };
  }

  private subscribeRaw(destination: string): StompSubscription | null {
    if (!this.client?.connected) return null;
    try {
      return this.client.subscribe(destination, (msg: IMessage) => {
        let payload: RealtimeMessage;
        try {
          payload = JSON.parse(msg.body) as RealtimeMessage;
        } catch {
          return;
        }
        this.topics.get(destination)?.handlers.forEach((h) => h(payload));
      });
    } catch {
      return null;
    }
  }

  private setConnected(value: boolean) {
    if (this.connected === value) return;
    this.connected = value;
    this.listeners.forEach((l) => l(value));
  }
}

export const realtime = new RealtimeClient();
