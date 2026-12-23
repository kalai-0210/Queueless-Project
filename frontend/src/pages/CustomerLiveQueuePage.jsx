import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  BellRing,
  Calendar,
  CalendarPlus,
  Clock,
  Eye,
  Loader2,
  RefreshCw,
  Ticket,
  Users
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import StatusBadge from '../components/StatusBadge';
import TokenBadge from '../components/TokenBadge';
import { getMyLiveQueue } from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDate, formatDisplayDateTime, formatDisplayTime } from '../utils/formatters';

const AUTO_REFRESH_MS = 12000;

function getTokenStatusCopy(status, waitingAhead, appointmentStatus) {
  switch (status) {
    case 'CALLED':
      return {
        label: 'Called',
        bannerTitle: 'Your token has been called',
        bannerText: 'Please proceed to the service counter now.'
      };
    case 'SERVING':
      return {
        label: 'Serving',
        bannerTitle: 'Currently serving your token',
        bannerText: 'Your appointment is actively being served at the counter.'
      };
    case 'WAITING':
      return {
        label: 'Waiting',
        bannerTitle:
          waitingAhead === 0
            ? 'You are next in the waiting queue'
            : `${waitingAhead} waiting ${waitingAhead === 1 ? 'token' : 'tokens'} ahead of you`,
        bannerText:
          appointmentStatus === 'BOOKED'
            ? 'Your appointment is BOOKED and awaiting staff confirmation before your token can be called.'
            : 'Your appointment is CONFIRMED. Queue status updates automatically every 12 seconds.'
      };
    case 'COMPLETED':
      return {
        label: 'Completed',
        bannerTitle: 'Visit completed',
        bannerText: 'This queue token has finished service.'
      };
    case 'CANCELLED':
      return {
        label: 'Cancelled',
        bannerTitle: 'Token cancelled',
        bannerText: 'This token is no longer part of the active queue.'
      };
    default:
      return {
        label: status || 'Unknown',
        bannerTitle: 'Queue status active',
        bannerText: ''
      };
  }
}

function getCounterStatusCopy(counterStatus, servingTokenNumber) {
  switch (counterStatus) {
    case 'SERVING':
      return {
        value: servingTokenNumber ? `Serving #${servingTokenNumber}` : 'Serving',
        hint: 'Counter is actively serving a customer'
      };
    case 'CALLED':
      return {
        value: 'Token Called',
        hint: 'A customer has been called to the counter'
      };
    case 'IDLE':
    default:
      return {
        value: 'Idle',
        hint: 'Counter is open for the next confirmed customer'
      };
  }
}

export default function CustomerLiveQueuePage() {
  const [queueItems, setQueueItems] = useState([]);
  const [selectedAppointmentId, setSelectedAppointmentId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [lastSynced, setLastSynced] = useState(null);

  const isFetchingRef = useRef(false);

  const loadQueue = useCallback(async ({ silent = false } = {}) => {
    if (silent && isFetchingRef.current) {
      return;
    }
    isFetchingRef.current = true;
    if (!silent) {
      setLoading(true);
    }
    try {
      const data = await getMyLiveQueue();
      const list = Array.isArray(data) ? data : [];
      setQueueItems(list);
      setLastSynced(new Date().toISOString());
      setError('');
      setSelectedAppointmentId((prev) => {
        if (list.length === 0) return null;
        if (prev && list.some((item) => item.appointmentId === prev)) {
          return prev;
        }
        return list[0].appointmentId;
      });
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
  }, []);

  useEffect(() => {
    loadQueue({ silent: false });
  }, [loadQueue]);

  useEffect(() => {
    if (!autoRefresh) return undefined;
    const intervalId = setInterval(() => {
      loadQueue({ silent: true });
    }, AUTO_REFRESH_MS);
    return () => clearInterval(intervalId);
  }, [autoRefresh, loadQueue]);

  const activeItem =
    queueItems.find((item) => item.appointmentId === selectedAppointmentId) ||
    queueItems[0] ||
    null;

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Live Queue Tracker</h1>
          <p>
            Follow your active appointment token number, queue position, and the token currently being served.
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
            onClick={() => loadQueue({ silent: false })}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
        </div>
      </div>

      {error && (
        <div style={{ marginBottom: '1rem' }}>
          <AlertBanner type="error" message={error} />
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => loadQueue({ silent: false })}
          >
            <RefreshCw size={16} />
            Retry
          </button>
        </div>
      )}

      {lastSynced && !loading && (
        <p className="queue-last-updated" style={{ marginTop: 0, marginBottom: '1rem' }}>
          Last updated: {formatDisplayDateTime(lastSynced)}
        </p>
      )}

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading your live queue status...</span>
        </div>
      ) : !error && queueItems.length === 0 ? (
        <section className="card empty-state">
          <Ticket size={36} color="var(--teal-600)" />
          <h2>No active queue tokens</h2>
          <p>
            You do not have any waiting, called, or currently serving appointment tokens right now.
            Book a new appointment to receive a live queue token automatically.
          </p>
          <div className="section-actions" style={{ justifyContent: 'center', marginTop: '0.5rem' }}>
            <Link to="/appointments/book" className="btn btn-primary">
              <CalendarPlus size={16} />
              Book Appointment
            </Link>
            <Link to="/appointments" className="btn btn-outline">
              View My Appointments
            </Link>
          </div>
        </section>
      ) : (
        <>
          {queueItems.length > 1 && (
            <div
              className="filter-bar"
              role="group"
              aria-label="Select one of your active queue tokens"
            >
              {queueItems.map((item) => (
                <button
                  key={item.appointmentId}
                  type="button"
                  className={`filter-pill ${
                    activeItem?.appointmentId === item.appointmentId ? 'active' : ''
                  }`}
                  onClick={() => setSelectedAppointmentId(item.appointmentId)}
                >
                  Token #{item.tokenNumber} · {item.serviceName} ({formatDisplayDate(item.appointmentDate)})
                </button>
              ))}
            </div>
          )}

          {activeItem && (() => {
            const statusCopy = getTokenStatusCopy(
              activeItem.tokenStatus,
              activeItem.waitingTokensAhead,
              activeItem.appointmentStatus
            );
            const chipClass = `token-state-chip token-state-${(
              activeItem.tokenStatus || 'waiting'
            ).toLowerCase()}`;

            return (
              <section className="customer-queue-grid">
                <article
                  className={`card customer-queue-hero ${
                    activeItem.tokenStatus === 'CALLED' || activeItem.tokenStatus === 'SERVING'
                      ? 'customer-queue-alert'
                      : ''
                  }`}
                >
                  <div className="now-serving-header">
                    <span className="now-serving-pill">
                      <Activity size={14} />
                      Your Active Token
                    </span>
                    <span className={chipClass}>{statusCopy.label}</span>
                  </div>

                  <div className="customer-token-spotlight">
                    <div className="now-serving-number">#{activeItem.tokenNumber}</div>
                    <div>
                      <TokenBadge
                        tokenNumber={activeItem.tokenNumber}
                        tokenStatus={activeItem.tokenStatus}
                        showStatus
                      />
                      <h2 className="customer-status-headline">{statusCopy.bannerTitle}</h2>
                      <p className="customer-status-subtext">{statusCopy.bannerText}</p>
                    </div>
                  </div>

                  {/* Estimated Waiting Time Section */}
                  <div
                    style={{
                      marginTop: '1rem',
                      padding: '0.95rem 1.05rem',
                      borderRadius: '0.75rem',
                      border: '1px solid var(--teal-200, #99f6e4)',
                      backgroundColor: activeItem.estimationAvailable
                        ? 'rgba(13, 148, 136, 0.06)'
                        : '#f8fafc'
                    }}
                  >
                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: '0.5rem',
                        flexWrap: 'wrap'
                      }}
                    >
                      <span
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: '0.4rem',
                          fontSize: '0.82rem',
                          fontWeight: 700,
                          textTransform: 'uppercase',
                          letterSpacing: '0.04em',
                          color: 'var(--teal-800)'
                        }}
                      >
                        <Clock size={14} />
                        Estimated Waiting Time
                      </span>
                      {activeItem.averageServiceDurationMinutes != null && (
                        <span style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                          Avg. service pace: ~{activeItem.averageServiceDurationMinutes} min/visit
                        </span>
                      )}
                    </div>
                    <div
                      style={{
                        fontSize: '1.25rem',
                        fontWeight: 700,
                        color: 'var(--text-primary)',
                        marginTop: '0.35rem'
                      }}
                    >
                      {activeItem.estimatedWaitingText || 'Estimate unavailable'}
                    </div>
                    {activeItem.estimationMessage && (
                      <p
                        style={{
                          margin: '0.3rem 0 0',
                          fontSize: '0.86rem',
                          color: 'var(--text-secondary)'
                        }}
                      >
                        {activeItem.estimationMessage}
                      </p>
                    )}
                  </div>

                  {(() => {
                    const counterCopy = getCounterStatusCopy(
                      activeItem.currentCounterStatus,
                      activeItem.currentlyServingTokenNumber
                    );
                    const confirmedAhead =
                      activeItem.confirmedWaitingAhead ?? activeItem.waitingTokensAhead ?? 0;

                    return (
                      <div className="customer-queue-metrics">
                        <div className="customer-metric-box">
                          <span className="customer-metric-label">Confirmed Ahead</span>
                          <span className="customer-metric-value">{confirmedAhead}</span>
                          <span className="customer-metric-hint">
                            Confirmed WAITING customers before yours
                          </span>
                        </div>

                        <div className="customer-metric-box">
                          <span className="customer-metric-label">Counter Status</span>
                          <span className="customer-metric-value" style={{ fontSize: '1.2rem' }}>
                            {counterCopy.value}
                          </span>
                          <span className="customer-metric-hint">{counterCopy.hint}</span>
                        </div>

                        <div className="customer-metric-box">
                          <span className="customer-metric-label">Total Waiting</span>
                          <span className="customer-metric-value">
                            {activeItem.totalWaitingTokens}
                          </span>
                          <span className="customer-metric-hint">
                            Waiting customers for this service &amp; date
                          </span>
                        </div>
                      </div>
                    );
                  })()}
                </article>

                <article className="card">
                  <h2 className="card-title">
                    <BellRing size={18} />
                    Appointment Summary
                  </h2>
                  <div className="detail-list">
                    <div className="detail-row">
                      <span className="detail-label">Reference</span>
                      <span className="detail-value">{activeItem.appointmentReference}</span>
                    </div>
                    <div className="detail-row">
                      <span className="detail-label">Service</span>
                      <span className="detail-value">{activeItem.serviceName}</span>
                    </div>
                    <div className="detail-row">
                      <span className="detail-label">Date</span>
                      <span className="detail-value">
                        <Calendar size={13} style={{ verticalAlign: 'text-bottom', marginRight: 4 }} />
                        {formatDisplayDate(activeItem.appointmentDate)}
                      </span>
                    </div>
                    <div className="detail-row">
                      <span className="detail-label">Preferred Time</span>
                      <span className="detail-value">
                        <Clock size={13} style={{ verticalAlign: 'text-bottom', marginRight: 4 }} />
                        {formatDisplayTime(activeItem.preferredTime)}
                      </span>
                    </div>
                    <div className="detail-row">
                      <span className="detail-label">Appointment Status</span>
                      <span className="detail-value">
                        <StatusBadge status={activeItem.appointmentStatus} />
                      </span>
                    </div>
                    <div className="detail-row" style={{ borderBottom: 'none' }}>
                      <span className="detail-label">Token Status</span>
                      <span className="detail-value">
                        <span className={chipClass}>{statusCopy.label}</span>
                      </span>
                    </div>
                  </div>

                  <div className="section-actions" style={{ marginTop: '1rem' }}>
                    <Link
                      to={`/appointments/${activeItem.appointmentId}`}
                      className="btn btn-primary"
                      style={{ width: '100%' }}
                    >
                      <Eye size={16} />
                      View Appointment Details
                    </Link>
                  </div>

                  <p className="customer-privacy-note">
                    <Users size={13} /> Queue counts exclude cancelled and completed tokens and never
                    display other customers&apos; details.
                  </p>
                </article>
              </section>
            );
          })()}
        </>
      )}
    </main>
  );
}
