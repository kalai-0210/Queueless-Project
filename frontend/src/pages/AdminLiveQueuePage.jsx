import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Activity,
  Calendar,
  Clock,
  FilterX,
  Layers,
  Loader2,
  RefreshCw,
  Ticket
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import TokenBadge from '../components/TokenBadge';
import {
  getAdminQueueSummary,
  getAdminQueueTokens,
  getAdminServices
} from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDate, formatDisplayDateTime, formatDisplayTime } from '../utils/formatters';
import { getTodayDateString } from '../utils/validation';

const AUTO_REFRESH_MS = 12000;

function formatTokenStatusLabel(status) {
  switch (status) {
    case 'WAITING':
      return 'Waiting';
    case 'CALLED':
      return 'Called';
    case 'SERVING':
      return 'Serving';
    case 'COMPLETED':
      return 'Completed';
    case 'CANCELLED':
      return 'Cancelled';
    default:
      return status || 'Unknown';
  }
}

export default function AdminLiveQueuePage() {
  const [services, setServices] = useState([]);
  const [selectedServiceId, setSelectedServiceId] = useState('');
  const [selectedDate, setSelectedDate] = useState(getTodayDateString());

  const [summary, setSummary] = useState(null);
  const [tokens, setTokens] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [lastSynced, setLastSynced] = useState(null);

  const isFetchingRef = useRef(false);

  useEffect(() => {
    let active = true;
    getAdminServices()
      .then((data) => {
        if (active) setServices(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        // Service filter list is supplementary; main queue calls report API errors
      });
    return () => {
      active = false;
    };
  }, []);

  const loadMonitoringData = useCallback(
    async ({ silent = false } = {}) => {
      if (!selectedDate) return;
      if (silent && isFetchingRef.current) return;

      isFetchingRef.current = true;
      if (!silent) {
        setLoading(true);
      }

      try {
        const filters = {
          date: selectedDate,
          serviceId: selectedServiceId ? Number(selectedServiceId) : undefined
        };
        const [summaryRes, tokensRes] = await Promise.all([
          getAdminQueueSummary(filters),
          getAdminQueueTokens(filters)
        ]);
        setSummary(summaryRes || null);
        setTokens(Array.isArray(tokensRes) ? tokensRes : []);
        setLastSynced(new Date().toISOString());
        setError('');
      } catch (err) {
        if (!silent) {
          setError(extractErrorMessage(err));
        }
      } finally {
        isFetchingRef.current = false;
        if (!silent) {
          setLoading(false);
        }
      }
    },
    [selectedDate, selectedServiceId]
  );

  useEffect(() => {
    loadMonitoringData({ silent: false });
  }, [loadMonitoringData]);

  useEffect(() => {
    if (!autoRefresh) return undefined;
    const intervalId = setInterval(() => {
      loadMonitoringData({ silent: true });
    }, AUTO_REFRESH_MS);
    return () => clearInterval(intervalId);
  }, [autoRefresh, loadMonitoringData]);

  const kpiCards = [
    {
      key: 'waiting',
      label: 'Waiting',
      value: summary?.totalWaiting ?? 0,
      accentClass: 'admin-kpi-waiting'
    },
    {
      key: 'called',
      label: 'Called',
      value: summary?.totalCalled ?? 0,
      accentClass: 'admin-kpi-called'
    },
    {
      key: 'serving',
      label: 'Serving',
      value: summary?.totalServing ?? 0,
      accentClass: 'admin-kpi-serving'
    },
    {
      key: 'completed',
      label: 'Completed',
      value: summary?.totalCompleted ?? 0,
      accentClass: 'admin-kpi-completed'
    },
    {
      key: 'cancelled',
      label: 'Cancelled',
      value: summary?.totalCancelled ?? 0,
      accentClass: 'admin-kpi-cancelled'
    }
  ];

  const serviceBreakdown = summary?.services || [];

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Admin Live Queue Monitoring</h1>
          <p>
            Read-only overview of token throughput, active counters, and queue counts across services.
          </p>
        </div>

        <div className="queue-header-actions">
          <label className="queue-autorefresh-toggle">
            <input
              type="checkbox"
              checked={autoRefresh}
              onChange={(e) => setAutoRefresh(e.target.checked)}
            />
            <span>Auto-refresh (12s)</span>
          </label>
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => setSelectedDate(getTodayDateString())}
          >
            <Calendar size={16} />
            Today
          </button>
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => loadMonitoringData({ silent: false })}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
        </div>
      </div>

      {/* Filters */}
      <section className="card" style={{ marginBottom: '1.25rem' }}>
        <div className="admin-filter-grid">
          <div className="field-group">
            <label htmlFor="admin-queue-service" className="field-label">
              Service Filter
            </label>
            <select
              id="admin-queue-service"
              className="field-select"
              value={selectedServiceId}
              onChange={(e) => setSelectedServiceId(e.target.value)}
            >
              <option value="">All Services</option>
              {services.map((svc) => (
                <option key={svc.id} value={String(svc.id)}>
                  {svc.name} {!svc.isActive ? '(Inactive)' : ''}
                </option>
              ))}
            </select>
          </div>

          <div className="field-group">
            <label htmlFor="admin-queue-date" className="field-label">
              Appointment Date
            </label>
            <input
              id="admin-queue-date"
              type="date"
              className="field-select"
              value={selectedDate}
              onChange={(e) => setSelectedDate(e.target.value)}
            />
          </div>

          {selectedServiceId && (
            <div style={{ display: 'flex', alignItems: 'flex-end' }}>
              <button
                type="button"
                className="btn btn-outline"
                onClick={() => setSelectedServiceId('')}
              >
                <FilterX size={15} />
                All Services
              </button>
            </div>
          )}
        </div>

        {lastSynced && (
          <p className="queue-last-updated">
            Last synced: {formatDisplayDateTime(lastSynced)} · Date:{' '}
            <strong>{formatDisplayDate(selectedDate)}</strong> · Total tokens:{' '}
            <strong>{summary?.totalTokens ?? 0}</strong>
          </p>
        )}
      </section>

      {error && (
        <div style={{ marginBottom: '1rem' }}>
          <AlertBanner type="error" message={error} />
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => loadMonitoringData({ silent: false })}
          >
            <RefreshCw size={16} />
            Retry
          </button>
        </div>
      )}

      {/* Five KPI Cards */}
      <section className="admin-queue-kpi-grid" aria-label="Live queue summary KPIs">
        {kpiCards.map((kpi) => (
          <article key={kpi.key} className={`card admin-kpi-card ${kpi.accentClass}`}>
            <span className="admin-kpi-label">{kpi.label}</span>
            <span className="admin-kpi-value">{kpi.value}</span>
          </article>
        ))}
      </section>

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading live queue monitoring data...</span>
        </div>
      ) : (
        <>
          {/* Per-service breakdown */}
          {!error && serviceBreakdown.length > 0 && (
            <section className="card" style={{ marginBottom: '1.25rem' }}>
              <div className="queue-section-header">
                <h2 className="card-title" style={{ marginBottom: 0 }}>
                  <Layers size={18} />
                  Service Queue Summary ({serviceBreakdown.length})
                </h2>
              </div>

              <div className="admin-service-summary-grid">
                {serviceBreakdown.map((svc) => (
                  <article key={svc.serviceId} className="admin-service-summary-card">
                    <div className="admin-service-summary-head">
                      <strong>{svc.serviceName}</strong>
                      <span className={`status-pill ${svc.isActive ? 'status-active' : 'status-inactive'}`}>
                        {svc.isActive ? 'Active' : 'Inactive'}
                      </span>
                    </div>

                    <div className="admin-service-counts">
                      <span>Waiting: <strong>{svc.waitingCount}</strong></span>
                      <span>Called: <strong>{svc.calledCount}</strong></span>
                      <span>Serving: <strong>{svc.servingCount}</strong></span>
                      <span>Completed: <strong>{svc.completedCount}</strong></span>
                      <span>Cancelled: <strong>{svc.cancelledCount}</strong></span>
                    </div>

                    <div className="admin-service-serving-row">
                      <span>
                        <Activity size={13} style={{ verticalAlign: 'text-bottom', marginRight: 4 }} />
                        Currently Serving:{' '}
                        <strong>
                          {svc.currentServingTokenNumbers?.length
                            ? svc.currentServingTokenNumbers.map((num) => `#${num}`).join(', ')
                            : 'None'}
                        </strong>
                      </span>
                    </div>
                  </article>
                ))}
              </div>
            </section>
          )}

          {/* Token Details Table */}
          {!error && tokens.length === 0 ? (
            <section className="card empty-state">
              <Ticket size={34} color="var(--teal-600)" />
              <h2>No queue tokens found</h2>
              <p>
                No queue tokens have been issued for{' '}
                <strong>{formatDisplayDate(selectedDate)}</strong>
                {selectedServiceId ? ' under the selected service.' : '.'}
              </p>
            </section>
          ) : (
            !error && (
              <section className="card">
                <div className="queue-section-header">
                  <h2 className="card-title" style={{ marginBottom: 0 }}>
                    <Ticket size={18} />
                    Queue Tokens ({tokens.length})
                  </h2>
                </div>

                <div style={{ overflowX: 'auto' }}>
                  <table className="users-table">
                    <thead>
                      <tr>
                        <th>Token Number</th>
                        <th>Service Name</th>
                        <th>Appointment Date</th>
                        <th>Preferred Time</th>
                        <th>Token Status</th>
                      </tr>
                    </thead>
                    <tbody>
                      {tokens.map((token) => {
                        const chipClass = `token-state-chip token-state-${(
                          token.status || 'waiting'
                        ).toLowerCase()}`;
                        return (
                          <tr key={token.tokenId}>
                            <td>
                              <TokenBadge tokenNumber={token.tokenNumber} />
                            </td>
                            <td>
                              <strong>{token.serviceName}</strong>
                            </td>
                            <td>{formatDisplayDate(token.appointmentDate)}</td>
                            <td>
                              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                                <Clock size={13} color="var(--text-muted)" />
                                {formatDisplayTime(token.preferredTime)}
                              </span>
                            </td>
                            <td>
                              <span className={chipClass}>
                                {formatTokenStatusLabel(token.status)}
                              </span>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              </section>
            )
          )}
        </>
      )}
    </main>
  );
}
