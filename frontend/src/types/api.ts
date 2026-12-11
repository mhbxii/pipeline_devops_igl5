export type ChaosType = 'NONE' | 'LATENCY' | 'ERROR' | 'CORRUPT' | 'DB_DOWN';

export type CircuitBreakerState = 'CLOSED' | 'OPEN' | 'HALF_OPEN' | 'UNKNOWN';

export interface ChaosMode {
  type: ChaosType;
  latencyMs: number;
  errorRate: number;
  instanceId?: string;
  port?: number;
}

export interface ChaosTestResult {
  scenario: string;
  httpStatus: number;
  status: string;
  fallbackUsed: boolean;
  message: string;
  result: unknown;
  attempts: number;
  circuitBreakerBefore: CircuitBreakerState;
  circuitBreakerAfter: CircuitBreakerState;
  durationMs: number;
  instanceId?: string;
  port?: number;
}

export interface LbCallDetail {
  callNumber: number;
  instanceId: string;
  port: number | null;
  status: string;
  durationMs: number;
  error?: string;
}

export interface LbTestResult {
  totalCalls: number;
  successfulCalls: number;
  failedCalls: number;
  distribution: Record<string, number>;
  calls: LbCallDetail[];
}

export interface CqrsEventItem {
  id: string;
  titre: string;
  description: string;
  dateDebut: string;
  dateFin: string;
  cout: number;
  capacite: number;
}

export interface CqrsHistoryEntry {
  eventId: string;
  eventType: string;
  sequenceNumber: number;
  timestamp: string;
  payload: Record<string, unknown>;
}

export interface RequestLogEntry {
  id: string;
  timestamp: string;
  method: string;
  endpoint: string;
  httpStatus: number;
  durationMs: number;
  fallbackUsed: boolean;
  instanceId?: string;
  note?: string;
}

export interface ServiceStatusInfo {
  name: string;
  healthUrl: string;
  status: 'UP' | 'DOWN' | 'UNKNOWN';
  instancesCount: number;
  instances: Array<{ instanceId: string; host: string; port: number; uri: string }>;
}
