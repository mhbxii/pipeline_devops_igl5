import { FormEvent, useCallback, useEffect, useMemo, useState } from 'react';
import {
  api,
  GATEWAY_BASE_URL,
  setGatewayCredentials,
  subscribeRequestLogs,
} from './services/gatewayClient';
import {
  ChaosMode,
  ChaosTestResult,
  CqrsEventItem,
  CqrsHistoryEntry,
  LbTestResult,
  RequestLogEntry,
} from './types/api';

type Tab = 'overview' | 'faults' | 'load' | 'cqrs' | 'logs';

const scenarios = [
  {
    id: 'AVAILABILITY',
    title: 'Indisponibilité du service',
    description: 'Arrête réellement les deux instances event-service, puis vérifie Retry et fallback.',
    expected: 'Fallback après les tentatives; le Circuit Breaker peut s’ouvrir.',
    icon: '01',
  },
  {
    id: 'LATENCY',
    title: 'Latence > 5 secondes',
    description: 'Ajoute réellement 6 secondes de délai réseau aux instances Event.',
    expected: 'Timeout et fallback, avec durée mesurée.',
    icon: '02',
  },
  {
    id: 'CORRUPT',
    title: 'Réponse corrompue',
    description: 'Modifie temporairement une capacité dans MySQL Event avec une valeur invalide.',
    expected: 'Validation distante, Retry et fallback.',
    icon: '03',
  },
  {
    id: 'BAD_URL',
    title: 'Erreur réseau / URL',
    description: 'Appelle réellement un client Feign configuré sur une URL volontairement invalide.',
    expected: 'Échec de connexion, Retry et fallback.',
    icon: '04',
  },
  {
    id: 'DB_DOWN',
    title: 'Dépendance indisponible',
    description: 'Arrête réellement le conteneur MySQL Event puis restaure sa disponibilité.',
    expected: 'Échec technique, Retry et fallback.',
    icon: '05',
  },
] as const;

const emptyCqrsEvent = (): Omit<CqrsEventItem, 'id'> => {
  const today = new Date();
  const start = new Date(today.getTime() + 24 * 60 * 60 * 1000);
  const end = new Date(start.getTime() + 24 * 60 * 60 * 1000);
  return {
    titre: '',
    description: '',
    dateDebut: start.toISOString().slice(0, 10),
    dateFin: end.toISOString().slice(0, 10),
    cout: 0,
    capacite: 10,
  };
};

function JsonOutput({ value }: { value: unknown }) {
  return <pre className="json-box">{JSON.stringify(value, null, 2)}</pre>;
}

function StatusBadge({ ok, text }: { ok: boolean | null; text: string }) {
  const className = ok === null ? 'badge-gray' : ok ? 'badge-green' : 'badge-red';
  return <span className={`badge ${className}`}>{text}</span>;
}

export default function App() {
  const [tab, setTab] = useState<Tab>('overview');
  const [username, setUsername] = useState('demo');
  const [password, setPassword] = useState('demo');
  const [authSaved, setAuthSaved] = useState(false);
  const [busy, setBusy] = useState(false);
  const [services, setServices] = useState<Record<string, Array<{ instanceId: string; host: string; port: number; uri: string }>>>({});
  const [health, setHealth] = useState<Record<string, boolean | null>>({});
  const [refreshError, setRefreshError] = useState('');
  const [result, setResult] = useState<unknown>(null);
  const [scenarioResult, setScenarioResult] = useState<ChaosTestResult | null>(null);
  const [logs, setLogs] = useState<RequestLogEntry[]>([]);
  const [lbResult, setLbResult] = useState<LbTestResult | null>(null);
  const [lbCalls, setLbCalls] = useState(20);
  const [eventId, setEventId] = useState(1);
  const [rateResults, setRateResults] = useState<Array<{ status: number; durationMs: number; error?: string }>>([]);
  const [cqrsEvents, setCqrsEvents] = useState<CqrsEventItem[]>([]);
  const [cqrsForm, setCqrsForm] = useState(emptyCqrsEvent);
  const [cqrsId, setCqrsId] = useState('');
  const [cqrsHistory, setCqrsHistory] = useState<CqrsHistoryEntry[] | null>(null);
  const [notice, setNotice] = useState('');

  useEffect(() => subscribeRequestLogs((entry) => {
    setLogs((current) => [entry, ...current].slice(0, 100));
  }), []);

  const refreshDashboard = useCallback(async () => {
    setRefreshError('');
    const discovery = await api.getGatewayServices();
    if (!discovery.ok || !discovery.data) {
      setRefreshError(discovery.error || 'Impossible de joindre le Gateway.');
      setServices({});
      setHealth({});
      return;
    }

    setServices(discovery.data.services || {});
    const checks = [
      ['event-service', '/api/events/actuator/health'],
      ['reservation-service', '/api/reservations/actuator/health'],
      ['event-cqrs-service', '/api/cqrs/actuator/health'],
    ] as const;
    const statuses = await Promise.all(checks.map(async ([name, path]) => {
      const response = await api.getHealth(path);
      return [name, response.ok && response.data?.status === 'UP'] as const;
    }));
    setHealth(Object.fromEntries(statuses));
  }, []);

  useEffect(() => {
    void refreshDashboard();
  }, [refreshDashboard]);

  const serviceCount = Object.values(services).reduce((total, entries) => total + entries.length, 0);
  const availableCount = Object.values(health).filter(Boolean).length;
  const discoveredServices = useMemo(
    () => Object.entries(services).sort(([a], [b]) => a.localeCompare(b)),
    [services]
  );

  const saveCredentials = (event: FormEvent) => {
    event.preventDefault();
    setGatewayCredentials(username.trim(), password);
    setAuthSaved(true);
    setNotice('Identifiants de session enregistrés.');
    void refreshDashboard();
  };

  const runScenario = async (scenario: string) => {
    setBusy(true);
    setNotice('');
    setScenarioResult(null);
    setResult(null);
    try {
      const response = await api.runRealChaosScenario(scenario, eventId);
      setScenarioResult(response.data);
      setResult(response.data ?? { error: response.error, httpStatus: response.status });
      if (!response.ok) setNotice(response.error || `Réponse HTTP ${response.status}`);
      else setNotice('Panne réelle exécutée puis automatiquement restaurée.');
    } finally {
      setBusy(false);
      void refreshDashboard();
    }
  };

  const checkResilientEvent = async () => {
    setBusy(true);
    setScenarioResult(null);
    setResult(null);
    setNotice('');
    try {
      const response = await api.getResilientEvent(eventId);
      setResult(response.data ?? { error: response.error, httpStatus: response.status });
      if (!response.ok) setNotice(response.error || `Réponse HTTP ${response.status}`);
      else setNotice('Réponse réelle reçue via reservation-service.');
    } finally {
      setBusy(false);
    }
  };

  const runLoadTest = async () => {
    setBusy(true);
    setResult(null);
    try {
      const response = await api.runLoadBalancingTest(lbCalls, eventId);
      setLbResult(response.data);
      setResult(response.data ?? { error: response.error });
      if (!response.ok) setNotice(response.error || `Réponse HTTP ${response.status}`);
      else setNotice('Test de répartition terminé.');
    } finally {
      setBusy(false);
    }
  };

  const runRateLimitTest = async () => {
    setBusy(true);
    setRateResults([]);
    const responses = await Promise.all(
      Array.from({ length: 12 }, () => api.callRateLimiterEndpoint())
    );
    setRateResults(responses.map((response) => ({
      status: response.status,
      durationMs: response.durationMs,
      error: response.error,
    })));
    setResult({
      totalRequests: responses.length,
      successful: responses.filter((response) => response.ok).length,
      rateLimited: responses.filter((response) => response.status === 429).length,
      details: responses.map(({ status, durationMs, error }) => ({ status, durationMs, error })),
    });
    setNotice('12 requêtes parallèles envoyées au Rate Limiter (limite configurée : 5/s).');
    setBusy(false);
  };

  const loadCqrsEvents = async () => {
    setBusy(true);
    const response = await api.getCqrsEvents();
    if (response.ok && response.data) setCqrsEvents(response.data);
    else setNotice(response.error || 'Chargement CQRS impossible.');
    setBusy(false);
  };

  const createCqrsEvent = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    const response = await api.createCqrsEvent(cqrsForm);
    setResult(response.data ?? { status: response.status, error: response.error });
    if (response.ok && response.data) {
      setCqrsId(response.data.id);
      setNotice(`Commande acceptée. Identifiant CQRS : ${response.data.id}`);
      await loadCqrsEvents();
    } else {
      setNotice(response.error || 'La commande CQRS a échoué.');
    }
    setBusy(false);
  };

  const getCqrsHistory = async () => {
    if (!cqrsId.trim()) return;
    setBusy(true);
    const response = await api.getCqrsHistory(cqrsId.trim());
    if (response.ok && response.data) setCqrsHistory(response.data);
    else setNotice(response.error || 'Historique CQRS indisponible.');
    setBusy(false);
  };

  const tabs: Array<{ id: Tab; label: string }> = [
    { id: 'overview', label: 'Vue d’ensemble' },
    { id: 'faults', label: 'Laboratoire de pannes' },
    { id: 'load', label: 'Charge & Rate Limit' },
    { id: 'cqrs', label: 'CQRS / Axon' },
    { id: 'logs', label: `Journal (${logs.length})` },
  ];

  return (
    <main className="app-shell">
      <header className="app-header">
        <div className="app-title">
          <div className="eyebrow">SPRING CLOUD · RESILIENCE LAB</div>
          <h1>Console de test microservices</h1>
          <p>Déclenchez une panne, observez Retry / Circuit Breaker / fallback et consultez la réponse.</p>
        </div>
        <div className="header-actions">
          <span className="gateway-pill">Gateway · {GATEWAY_BASE_URL}</span>
          <a className="btn btn-quiet" href="http://localhost:3000" target="_blank" rel="noreferrer">Grafana ↗</a>
          <a className="btn btn-quiet" href="http://localhost:9411" target="_blank" rel="noreferrer">Zipkin ↗</a>
        </div>
      </header>

      <form className="auth-bar" onSubmit={saveCredentials}>
        <div>
          <strong>Accès Gateway</strong>
          <span className="muted">HTTP Basic · défaut démo : demo / demo</span>
        </div>
        <label className="auth-field">
          <span>Utilisateur</span>
          <input className="input" value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" />
        </label>
        <label className="auth-field">
          <span>Mot de passe</span>
          <input className="input" type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" placeholder="demo" />
        </label>
        <button className="btn btn-primary" type="submit">Connexion</button>
        <StatusBadge ok={authSaved} text={authSaved ? 'Identifiants enregistrés' : 'Session démo'} />
      </form>

      <nav className="tabs-nav" aria-label="Sections de la console">
        {tabs.map((item) => (
          <button key={item.id} className={`tab-btn ${tab === item.id ? 'active' : ''}`} onClick={() => setTab(item.id)}>
            {item.label}
          </button>
        ))}
        <button className="btn btn-quiet refresh-btn" onClick={() => void refreshDashboard()} disabled={busy}>↻ Actualiser l’état</button>
      </nav>

      {notice && <div className="notice" role="status">{notice}</div>}
      {refreshError && <div className="alert-error">{refreshError}. Vérifiez les identifiants et que le Gateway (8080) est démarré.</div>}

      {tab === 'overview' && (
        <section className="grid">
          <div className="metric-grid">
            <article className="metric-card"><span>Instances découvertes</span><strong>{serviceCount}</strong><small>Enregistrées dans Eureka</small></article>
            <article className="metric-card"><span>Services sains</span><strong>{availableCount}<i> / 3</i></strong><small>Vérification Actuator via Gateway</small></article>
            <article className="metric-card"><span>Appels récents</span><strong>{logs.length}</strong><small>Journal de cette session</small></article>
            <article className="metric-card"><span>Observabilité</span><strong className="metric-word">Active</strong><small>Prometheus · Grafana · Zipkin</small></article>
          </div>
          <div className="panel">
            <div className="panel-header"><div><h2>Services découverts</h2><p className="muted">État Eureka et santé HTTP des services métiers.</p></div></div>
            {discoveredServices.length === 0 ? <p className="muted">Aucun service annoncé pour le moment.</p> : (
              <div className="service-grid">
                {discoveredServices.map(([name, instances]) => (
                  <article className="card service-card" key={name}>
                    <div className="service-card-title"><h3>{name}</h3><StatusBadge ok={health[name] ?? null} text={health[name] === undefined ? 'DÉCOUVERT' : health[name] ? 'UP' : 'DOWN'} /></div>
                    <p className="muted">{instances.length} instance(s)</p>
                    {instances.map((instance) => <div className="instance-line mono" key={instance.instanceId}>{instance.instanceId} · {instance.host}:{instance.port}</div>)}
                  </article>
                ))}
              </div>
            )}
          </div>
          <div className="panel">
            <div className="panel-header"><div><h2>Outils de supervision</h2><p className="muted">Ouvrez les vues associées pour inspecter les métriques et traces générées.</p></div></div>
            <div className="link-grid">
              <a className="tool-link" href="http://localhost:9090" target="_blank" rel="noreferrer"><strong>Prometheus</strong><span>Targets & métriques · :9090</span></a>
              <a className="tool-link" href="http://localhost:3000" target="_blank" rel="noreferrer"><strong>Grafana</strong><span>Dashboard · admin / admin · :3000</span></a>
              <a className="tool-link" href="http://localhost:9411" target="_blank" rel="noreferrer"><strong>Zipkin</strong><span>Traces distribuées · :9411</span></a>
              <a className="tool-link" href="http://localhost:8761" target="_blank" rel="noreferrer"><strong>Eureka</strong><span>Registre de services · :8761</span></a>
            </div>
          </div>
        </section>
      )}

      {tab === 'faults' && (
        <section className="grid">
          <div className="panel">
            <div className="panel-header"><div><h2>Observer une panne réelle</h2><p className="muted">Injectez une panne manuellement avec Docker ou SQL, puis vérifiez ici la réponse de reservation-service.</p></div></div>
            <div className="inline-form">
              <label className="form-group"><span>ID événement à vérifier</span><input className="input" type="number" min={1} value={eventId} onChange={(event) => setEventId(Number(event.target.value))} /></label>
              <button className="btn btn-primary" disabled={busy || eventId < 1} onClick={() => void checkResilientEvent()}>Appeler le service résilient</button>
            </div>
            <p className="hint">Les pannes réelles (arrêt de conteneur, réseau, MySQL ou latence) se déclenchent dans Docker; ce bouton n’injecte aucune panne.</p>
            {!scenarioResult && result !== null && <JsonOutput value={result} />}
          </div>
          <div className="panel">
            <div className="panel-header"><div><h2>Déclencher une panne réelle</h2><p className="muted">Chaque bouton pilote réellement Docker, puis restaure automatiquement la ressource affectée.</p></div></div>
            <div className="scenario-grid">
              {scenarios.map((scenario) => (
                <article className="card scenario-card" key={scenario.id}>
                  <div className="scenario-number">{scenario.icon}</div>
                  <h3>{scenario.title}</h3>
                  <p>{scenario.description}</p>
                  <div className="expected"><b>Résultat attendu</b><span>{scenario.expected}</span></div>
                  <button className={`btn ${scenario.id === 'BAD_URL' ? 'btn-warning' : 'btn-danger'}`} disabled={busy} onClick={() => void runScenario(scenario.id)}>
                    {busy ? 'Exécution…' : 'Lancer la panne réelle'}
                  </button>
                </article>
              ))}
            </div>
            <p className="hint">Ces actions pilotent Docker depuis Reservation Service. Le conteneur Reservation doit avoir accès à /var/run/docker.sock.</p>
          </div>
          {scenarioResult && (
            <div className="panel">
              <div className="panel-header"><div><h2>Résultat du scénario · {scenarioResult.scenario}</h2><p className="muted">{scenarioResult.message}</p></div><StatusBadge ok={!scenarioResult.fallbackUsed} text={scenarioResult.fallbackUsed ? 'FALLBACK' : 'RÉUSSI'} /></div>
              <div className="result-metrics">
                <div><span>Code de résultat réel</span><strong>{scenarioResult.httpStatus}</strong></div>
                <div><span>Tentatives</span><strong>{scenarioResult.attempts}</strong></div>
                <div><span>Durée</span><strong>{scenarioResult.durationMs} ms</strong></div>
                <div><span>Circuit Breaker</span><strong>{scenarioResult.circuitBreakerBefore} → {scenarioResult.circuitBreakerAfter}</strong></div>
                <div><span>Instance</span><strong>{scenarioResult.instanceId || '—'}{scenarioResult.port ? ` · :${scenarioResult.port}` : ''}</strong></div>
              </div>
              <JsonOutput value={scenarioResult} />
            </div>
          )}
          {!scenarioResult && result !== null && <div className="panel"><div className="panel-header"><h2>Réponse brute</h2></div><JsonOutput value={result} /></div>}
        </section>
      )}

      {tab === 'load' && (
        <section className="grid grid-2">
          <div className="panel">
            <div className="panel-header"><div><h2>Équilibrage de charge</h2><p className="muted">Envoie plusieurs appels Feign et affiche l’instance qui répond à chacun.</p></div></div>
            <div className="inline-form">
              <label className="form-group"><span>Nombre d’appels (1–100)</span><input className="input" type="number" min={1} max={100} value={lbCalls} onChange={(event) => setLbCalls(Number(event.target.value))} /></label>
              <label className="form-group"><span>ID événement</span><input className="input" type="number" min={1} value={eventId} onChange={(event) => setEventId(Number(event.target.value))} /></label>
              <button className="btn btn-primary" disabled={busy} onClick={() => void runLoadTest()}>Tester la répartition</button>
            </div>
            {lbResult && (
              <>
                <div className="result-metrics compact">
                  <div><span>Appels réussis</span><strong>{lbResult.successfulCalls}</strong></div>
                  <div><span>Échecs</span><strong>{lbResult.failedCalls}</strong></div>
                  <div><span>Instances</span><strong>{Object.keys(lbResult.distribution).length}</strong></div>
                </div>
                <div className="distribution">
                  {Object.entries(lbResult.distribution).map(([instance, count]) => (
                    <div className="bar-row" key={instance}><span className="bar-label">{instance}</span><div className="bar-track"><div className="bar-fill bar-fill-blue" style={{ width: `${Math.max(3, (count / Math.max(lbResult.totalCalls, 1)) * 100)}%` }} /></div><b>{count}</b></div>
                  ))}
                </div>
                <div className="table-wrap"><table><thead><tr><th>#</th><th>Instance</th><th>Port</th><th>État</th><th>Durée</th></tr></thead><tbody>
                  {lbResult.calls.map((call) => <tr key={call.callNumber}><td>{call.callNumber}</td><td className="mono">{call.instanceId}</td><td>{call.port ?? '—'}</td><td>{call.status}</td><td>{call.durationMs} ms</td></tr>)}
                </tbody></table></div>
              </>
            )}
          </div>
          <div className="panel">
            <div className="panel-header"><div><h2>Rate Limiter · 5 req/s</h2><p className="muted">Envoie 12 appels concurrents et compte les réponses acceptées / refusées.</p></div></div>
            <button className="btn btn-warning" disabled={busy} onClick={() => void runRateLimitTest()}>Envoyer 12 requêtes en parallèle</button>
            {rateResults.length > 0 && <div className="rate-summary">
              <span className="badge badge-green">Acceptées: {rateResults.filter((item) => item.status >= 200 && item.status < 300).length}</span>
              <span className="badge badge-red">Refusées (429): {rateResults.filter((item) => item.status === 429).length}</span>
              <span className="badge badge-gray">Autres: {rateResults.filter((item) => item.status !== 429 && (item.status < 200 || item.status >= 300)).length}</span>
            </div>}
            {rateResults.length > 0 && <div className="timeline">{rateResults.map((item, index) => <div className="timeline-item" key={`${index}-${item.status}`}><span className={`status-dot ${item.status === 429 ? 'dot-red' : item.status >= 200 && item.status < 300 ? 'dot-green' : 'dot-gray'}`} /><span>#{index + 1} · HTTP {item.status || 'réseau'}</span><span className="muted">{item.durationMs} ms {item.error ? `· ${item.error}` : ''}</span></div>)}</div>}
          </div>
          {result !== null && <div className="panel full-width"><div className="panel-header"><h2>Réponse JSON</h2></div><JsonOutput value={result} /></div>}
        </section>
      )}

      {tab === 'cqrs' && (
        <section className="grid grid-2">
          <div className="panel">
            <div className="panel-header"><div><h2>Créer un événement CQRS</h2><p className="muted">Commande Axon → événement → projection de lecture MySQL.</p></div></div>
            <form onSubmit={(event) => void createCqrsEvent(event)}>
              <label className="form-group"><span>Titre</span><input required className="input" value={cqrsForm.titre} onChange={(event) => setCqrsForm({ ...cqrsForm, titre: event.target.value })} /></label>
              <label className="form-group"><span>Description</span><input className="input" value={cqrsForm.description} onChange={(event) => setCqrsForm({ ...cqrsForm, description: event.target.value })} /></label>
              <div className="inline-form">
                <label className="form-group"><span>Date début</span><input required className="input" type="date" value={cqrsForm.dateDebut} onChange={(event) => setCqrsForm({ ...cqrsForm, dateDebut: event.target.value })} /></label>
                <label className="form-group"><span>Date fin</span><input required className="input" type="date" value={cqrsForm.dateFin} onChange={(event) => setCqrsForm({ ...cqrsForm, dateFin: event.target.value })} /></label>
              </div>
              <div className="inline-form">
                <label className="form-group"><span>Coût</span><input className="input" type="number" min={0} step="0.01" value={cqrsForm.cout} onChange={(event) => setCqrsForm({ ...cqrsForm, cout: Number(event.target.value) })} /></label>
                <label className="form-group"><span>Capacité</span><input className="input" type="number" min={1} value={cqrsForm.capacite} onChange={(event) => setCqrsForm({ ...cqrsForm, capacite: Number(event.target.value) })} /></label>
              </div>
              <button className="btn btn-primary" disabled={busy} type="submit">Envoyer la commande</button>
              <button className="btn btn-quiet" disabled={busy} type="button" onClick={() => void loadCqrsEvents()}>Recharger les lectures</button>
            </form>
            {result !== null && <div className="output-spaced"><JsonOutput value={result} /></div>}
          </div>
          <div className="panel">
            <div className="panel-header"><div><h2>Modèle de lecture & historique</h2><p className="muted">Les projections peuvent apparaître après la publication de l’événement.</p></div><button className="btn btn-quiet" onClick={() => void loadCqrsEvents()} disabled={busy}>↻ Charger</button></div>
            <div className="table-wrap"><table><thead><tr><th>Titre</th><th>ID</th><th>Dates</th><th>Places</th></tr></thead><tbody>
              {cqrsEvents.map((item) => <tr key={item.id}><td>{item.titre}</td><td className="mono">{item.id}</td><td>{item.dateDebut} → {item.dateFin}</td><td>{item.capacite}</td></tr>)}
              {cqrsEvents.length === 0 && <tr><td colSpan={4} className="muted">Aucun résultat chargé.</td></tr>}
            </tbody></table></div>
            <div className="history-form">
              <label className="form-group"><span>ID pour consulter l’historique d’événements</span><input className="input" value={cqrsId} onChange={(event) => setCqrsId(event.target.value)} placeholder="UUID retourné à la création" /></label>
              <button className="btn btn-primary" disabled={busy || !cqrsId.trim()} onClick={() => void getCqrsHistory()}>Lire l’historique Axon</button>
            </div>
            {cqrsHistory && <div className="output-spaced"><JsonOutput value={cqrsHistory} /></div>}
          </div>
        </section>
      )}

      {tab === 'logs' && (
        <section className="panel">
          <div className="panel-header"><div><h2>Journal des appels</h2><p className="muted">Code HTTP, durée, fallback et instance pour chaque requête de test.</p></div><button className="btn btn-quiet" onClick={() => setLogs([])}>Effacer le journal</button></div>
          <div className="table-wrap"><table><thead><tr><th>Heure</th><th>Méthode</th><th>Endpoint</th><th>HTTP</th><th>Durée</th><th>Résultat</th><th>Instance / erreur</th></tr></thead><tbody>
            {logs.map((entry) => <tr key={entry.id}><td>{entry.timestamp}</td><td><span className="method-tag">{entry.method}</span></td><td className="mono">{entry.endpoint}</td><td><StatusBadge ok={entry.httpStatus >= 200 && entry.httpStatus < 300} text={entry.httpStatus ? String(entry.httpStatus) : 'RÉSEAU'} /></td><td>{entry.durationMs} ms</td><td>{entry.fallbackUsed ? <span className="badge badge-orange">FALLBACK</span> : '—'}</td><td className="muted">{entry.instanceId || entry.note || '—'}</td></tr>)}
            {logs.length === 0 && <tr><td colSpan={7} className="muted">Aucun appel enregistré.</td></tr>}
          </tbody></table></div>
        </section>
      )}

      <footer className="app-footer">Console pédagogique · les URL de supervision sont configurées pour un démarrage local/Docker sur localhost.</footer>
    </main>
  );
}
