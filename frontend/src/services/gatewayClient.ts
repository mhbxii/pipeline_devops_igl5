import {
  ChaosMode,
  ChaosTestResult,
  CircuitBreakerState,
  CqrsEventItem,
  CqrsHistoryEntry,
  LbTestResult,
  RequestLogEntry,
} from '../types/api';

export const GATEWAY_BASE_URL =
  import.meta.env.VITE_GATEWAY_URL || 'http://localhost:8080';

let credentials = '';

export function setGatewayCredentials(username: string, password: string): void {
  credentials = window.btoa(`${username}:${password}`);
  sessionStorage.setItem('gateway-credentials', credentials);
}

function getCredentials(): string {
  if (!credentials) credentials = sessionStorage.getItem('gateway-credentials') || '';
  return credentials;
}

type LogListener = (entry: RequestLogEntry) => void;
const listeners = new Set<LogListener>();

export function subscribeRequestLogs(listener: LogListener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function emitLog(entry: RequestLogEntry) {
  listeners.forEach((cb) => cb(entry));
}

export interface GatewayCallResult<T> {
  ok: boolean;
  status: number;
  durationMs: number;
  data: T | null;
  error?: string;
}

export async function requestGateway<T>(
  path: string,
  options: RequestInit = {},
  silentLog = false
): Promise<GatewayCallResult<T>> {
  const method = (options.method || 'GET').toUpperCase();
  const url = `${GATEWAY_BASE_URL}${path}`;
  const start = performance.now();

  try {
    const response = await fetch(url, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        ...(getCredentials() ? { Authorization: `Basic ${getCredentials()}` } : {}),
        ...(options.headers || {}),
      },
    });
    const durationMs = Math.round(performance.now() - start);
    const text = await response.text();
    let parsed: T | null = null;
    if (text) {
      try {
        parsed = JSON.parse(text) as T;
      } catch {
        parsed = text as unknown as T;
      }
    }

    const obj = parsed as Record<string, unknown> | null;
    const fallbackUsed = Boolean(
      obj && (obj.fallbackUsed === true || obj.status === 'FALLBACK')
    );
    const instanceId =
      obj && typeof obj.instanceId === 'string' ? obj.instanceId : undefined;

    if (!silentLog) {
      emitLog({
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        timestamp: new Date().toLocaleTimeString('fr-FR'),
        method,
        endpoint: path,
        httpStatus: response.status,
        durationMs,
        fallbackUsed,
        instanceId,
      });
    }

    return {
      ok: response.ok,
      status: response.status,
      durationMs,
      data: parsed,
      error: response.ok
        ? undefined
        : (obj && typeof obj.message === 'string' && obj.message) ||
          `HTTP ${response.status}`,
    };
  } catch (err) {
    const durationMs = Math.round(performance.now() - start);
    const message = err instanceof Error ? err.message : 'Erreur réseau';
    if (!silentLog) {
      emitLog({
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        timestamp: new Date().toLocaleTimeString('fr-FR'),
        method,
        endpoint: path,
        httpStatus: 0,
        durationMs,
        fallbackUsed: false,
        note: message,
      });
    }
    return {
      ok: false,
      status: 0,
      durationMs,
      data: null,
      error: message,
    };
  }
}

export const api = {
  getGatewayServices: () =>
    requestGateway<{
      serviceCount: number;
      services: Record<
        string,
        Array<{ instanceId: string; host: string; port: number; uri: string }>
      >;
    }>('/api/gateway/services', {}, true),

  getHealth: (actuatorPath: string) =>
    requestGateway<{ status: string }>(actuatorPath, {}, true),

  getCircuitBreakers: (actuatorPath: string) =>
    requestGateway<{
      circuitBreakers?: Record<
        string,
        { state?: CircuitBreakerState; failureRate?: string; bufferedCalls?: number }
      >;
    }>(actuatorPath, {}, true),

  getChaosMode: () => requestGateway<ChaosMode>('/api/events/chaos/mode'),

  setChaosMode: (mode: ChaosMode) =>
    requestGateway<ChaosMode>('/api/events/chaos/mode', {
      method: 'POST',
      body: JSON.stringify(mode),
    }),

  runChaosScenario: (scenario: string, applyChaos = true) =>
    requestGateway<ChaosTestResult>(
      `/api/reservations/chaos/test/${scenario}?applyChaos=${applyChaos}`
    ),

  runRealChaosScenario: (scenario: string, eventId = 1) =>
    requestGateway<ChaosTestResult>(
      `/api/reservations/chaos/real/${scenario}?eventId=${eventId}`,
      { method: 'POST' }
    ),

  runBadUrlTest: () =>
    requestGateway<ChaosTestResult>('/api/reservations/chaos/bad-url'),

  getResilientEvent: (eventId: number) =>
    requestGateway<Record<string, unknown>>(`/api/reservations/events/${eventId}`),

  resetCircuitBreaker: () =>
    requestGateway<{ status: string; state: CircuitBreakerState }>(
      '/api/reservations/resilience/reset',
      { method: 'POST' }
    ),

  callRateLimiterEndpoint: () =>
    requestGateway<Record<string, unknown>>('/api/reservations/rate-limit-test'),

  runLoadBalancingTest: (calls = 10, eventId = 1) =>
    requestGateway<LbTestResult>(`/api/reservations/lb-test?calls=${calls}&eventId=${eventId}`),

  getCqrsEvents: () => requestGateway<CqrsEventItem[]>('/api/cqrs/events'),

  createCqrsEvent: (payload: Omit<CqrsEventItem, 'id'>) =>
    requestGateway<{ id: string; status: string; message: string }>(
      '/api/cqrs/events',
      { method: 'POST', body: JSON.stringify(payload) }
    ),

  updateCqrsEvent: (id: string, payload: Omit<CqrsEventItem, 'id'>) =>
    requestGateway<{ id: string; status: string; message: string }>(
      `/api/cqrs/events/${id}`,
      { method: 'PUT', body: JSON.stringify(payload) }
    ),

  deleteCqrsEvent: (id: string) =>
    requestGateway<{ id: string; status: string }>(
      `/api/cqrs/events/${id}`,
      { method: 'DELETE' }
    ),

  getCqrsHistory: (id: string) =>
    requestGateway<CqrsHistoryEntry[]>(`/api/cqrs/events/${id}/history`),
};
