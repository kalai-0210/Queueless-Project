import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  BellRing,
  Calendar,
  CheckCircle2,
  Clock,
  Eye,
  Hash,
  Loader2,
  Megaphone,
  Play,
  RefreshCw,
  User,
  Users,
  XCircle
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import ConfirmDialog from '../components/ConfirmDialog';
import StatusBadge from '../components/StatusBadge';
import TokenBadge from '../components/TokenBadge';
import {
  callNextQueueToken,
  getActiveServices,
  getStaffQueue,
  updateStaffAppointmentStatus,
  updateStaffTokenStatus
} from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDate, formatDisplayDateTime, formatDisplayTime } from '../utils/formatters';
import { getTodayDateString } from '../utils/validation';

const AUTO_REFRESH_MS = 10000;

const QUEUE_SECTIONS = [
  {
    key: 'serving',
    title: 'Currently Serving',
    status: 'SERVING',
    emptyText: 'No token is currently being served for this service and date.',
    accentClass: 'queue-section-serving'
  },
  {
    key: 'called',
    title: 'Called Tokens',
    status: 'CALLED',
    emptyText: 'No tokens have been called yet.',
    accentClass: 'queue-section-called'
  },
  {
    key: 'waiting',
    title: 'Confirmed Waiting Queue',
    status: 'WAITING',
    emptyText: 'No confirmed waiting tokens ready to call for this service and date.',
    accentClass: 'queue-section-waiting'
  },
  {
    key: 'pendingConfirmation',
    title: 'Awaiting Confirmation (Booked)',
    status: 'WAITING',
    emptyText: 'No unconfirmed booked appointments awaiting review.',
    accentClass: 'queue-section-waiting'
  },
  {
    key: 'completed',
    title: 'Completed Tokens',
    status: 'COMPLETED',
    emptyText: 'No tokens have been completed yet.',
    accentClass: 'queue-section-completed'
  },
  {
    key: 'cancelled',
    title: 'Cancelled Tokens',
    status: 'CANCELLED',
    emptyText: 'No cancelled tokens for this service and date.',
    accentClass: 'queue-section-cancelled'
  }
];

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

export default function StaffLiveQueuePage() {
  const [services, setServices] = useState([]);
  const [servicesLoading, setServicesLoading] = useState(true);
  const [selectedServiceId, setSelectedServiceId] = useState('');
  const [selectedDate, setSelectedDate] = useState(getTodayDateString());

  const [queueData, setQueueData] = useState(null);
  const [queueLoading, setQueueLoading] = useState(false);
  const [error, setError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');
  const [callingNext, setCallingNext] = useState(false);
  const [busyTokenId, setBusyTokenId] = useState(null);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [lastUpdated, setLastUpdated] = useState(null);
  const [cancelDialogToken, setCancelDialogToken] = useState(null);
  const [confirmDialogToken, setConfirmDialogToken] = useState(null);
  const [confirmingAppointment, setConfirmingAppointment] = useState(false);

  const isFetchingRef = useRef(false);

  const loadServices = useCallback(async () => {
    setServicesLoading(true);
    setError('');
    try {
      const data = await getActiveServices();
      const list = Array.isArray(data) ? data : [];
      setServices(list);
      if (list.length > 0) {
        setSelectedServiceId((prev) => prev || String(list[0].id));
      }
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setServicesLoading(false);
    }
  }, []);

  useEffect(() => {
    loadServices();
  }, [loadServices]);

  const fetchQueue = useCallback(
    async ({ silent = false } = {}) => {
      if (!selectedServiceId || !selectedDate) {
        return;
      }
      if (silent && isFetchingRef.current) {
        return;
      }
      isFetchingRef.current = true;
      if (!silent) {
        setQueueLoading(true);
      }
      try {
        const data = await getStaffQueue(Number(selectedServiceId), selectedDate);
        setQueueData(data);
        setLastUpdated(new Date().toISOString());
        if (!silent) {
          setError('');
        }
      } catch (err) {
        if (!silent) {
          setError(extractErrorMessage(err));
        }
      } finally {
        isFetchingRef.current = false;
        if (!silent) {
          setQueueLoading(false);
        }
      }
    },
    [selectedServiceId, selectedDate]
  );

  useEffect(() => {
    if (selectedServiceId && selectedDate) {
      fetchQueue({ silent: false });
    }
  }, [selectedServiceId, selectedDate, fetchQueue]);

  useEffect(() => {
    if (!autoRefresh || !selectedServiceId || !selectedDate) {
      return undefined;
    }
    const intervalId = setInterval(() => {
      fetchQueue({ silent: true });
    }, AUTO_REFRESH_MS);
    return () => clearInterval(intervalId);
  }, [autoRefresh, selectedServiceId, selectedDate, fetchQueue]);

  const handleCallNext = async () => {
    if (!selectedServiceId || !selectedDate) return;
    setCallingNext(true);
    setError('');
    setSuccessMessage('');
    try {
      const called = await callNextQueueToken(Number(selectedServiceId), selectedDate);
      setSuccessMessage(
        `Token #${called.tokenNumber} (${called.appointmentReference}) has been called to the counter.`
      );
      await fetchQueue({ silent: true });
    } catch (err) {
      setError(extractErrorMessage(err));
      if (err?.response?.status === 409) {
        await fetchQueue({ silent: true });
      }
    } finally {
      setCallingNext(false);
    }
  };

  const handleStatusTransition = async (token, nextStatus) => {
    setBusyTokenId(token.id);
    setError('');
    setSuccessMessage('');
    try {
      const updated = await updateStaffTokenStatus(token.id, nextStatus);
      setSuccessMessage(
        `Token #${updated.tokenNumber} (${updated.appointmentReference}) is now ${formatTokenStatusLabel(updated.status)}.`
      );
      setCancelDialogToken(null);
      await fetchQueue({ silent: true });
    } catch (err) {
      setError(extractErrorMessage(err));
      setCancelDialogToken(null);
    } finally {
      setBusyTokenId(null);
    }
  };

  const handleConfirmAppointment = async (token) => {
    if (!token) return;
    setConfirmingAppointment(true);
    setError('');
    setSuccessMessage('');
    try {
      await updateStaffAppointmentStatus(token.appointmentId, 'CONFIRMED');
      setSuccessMessage(
        `Appointment ${token.appointmentReference} confirmed. Token #${token.tokenNumber} is now eligible for Call Next Token.`
      );
      setConfirmDialogToken(null);
      await fetchQueue({ silent: true });
    } catch (err) {
      setError(extractErrorMessage(err));
      setConfirmDialogToken(null);
    } finally {
      setConfirmingAppointment(false);
    }
  };

  const currentServing = queueData?.currentServing || null;
  const calledTokens = queueData?.called || [];
  const servingTokens = queueData?.serving || [];
  const activeCounterToken = servingTokens[0] || calledTokens[0] || null;
  const isCounterBusy = Boolean(activeCounterToken);
  const waitingCount = queueData?.waiting?.length || 0;
  const pendingCount = queueData?.pendingConfirmation?.length || 0;
  const calledCount = calledTokens.length;
  const servingCount = servingTokens.length;
  const completedCount = queueData?.completed?.length || 0;
  const allTokens = queueData?.allTokens || [];

  const canCancelToken = (status) =>
    status === 'WAITING' || status === 'CALLED' || status === 'SERVING';

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Live Queue Management</h1>
          <p>
            Call waiting tokens in sequence, update active counter statuses, and track today&apos;s service flow.
          </p>
        </div>

        <div className="queue-header-actions">
          <label className="queue-autorefresh-toggle">
            <input
              type="checkbox"
              checked={autoRefresh}
              onChange={(e) => setAutoRefresh(e.target.checked)}
            />
            <span>Auto-refresh (10s)</span>
          </label>
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => fetchQueue({ silent: false })}
            disabled={queueLoading || !selectedServiceId}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
          <Link to="/staff/appointments" className="btn btn-outline">
            Appointments Desk
          </Link>
        </div>
      </div>

      {/* Service & Date Selection */}
      <section className="card" style={{ marginBottom: '1.25rem' }}>
        <div className="queue-controls-grid">
          <div className="field-group">
            <label htmlFor="queue-service" className="field-label">
              Service Counter
            </label>
            <select
              id="queue-service"
              className="field-select"
              value={selectedServiceId}
              disabled={servicesLoading || services.length === 0}
              onChange={(e) => {
                setSelectedServiceId(e.target.value);
                setSuccessMessage('');
              }}
            >
              {services.length === 0 ? (
                <option value="">No active services available</option>
              ) : (
                services.map((svc) => (
                  <option key={svc.id} value={String(svc.id)}>
                    {svc.name} ({svc.durationMinutes} min)
                  </option>
                ))
              )}
            </select>
          </div>

          <div className="field-group">
            <label htmlFor="queue-date" className="field-label">
              Appointment Date
            </label>
            <input
              id="queue-date"
              type="date"
              className="field-select"
              value={selectedDate}
              onChange={(e) => {
                setSelectedDate(e.target.value);
                setSuccessMessage('');
              }}
            />
          </div>

          <div className="queue-call-next-box">
            <button
              type="button"
              className="btn btn-primary queue-call-next-btn"
              onClick={handleCallNext}
              disabled={
                callingNext ||
                queueLoading ||
                !selectedServiceId ||
                isCounterBusy ||
                waitingCount === 0
              }
            >
              {callingNext ? (
                <>
                  <Loader2 size={17} className="spin" />
                  Calling Next...
                </>
              ) : isCounterBusy ? (
                <>
                  <Activity size={17} />
                  Counter Busy (#{activeCounterToken.tokenNumber})
                </>
              ) : (
                <>
                  <Megaphone size={17} />
                  Call Next Token {waitingCount > 0 ? `(${waitingCount} Confirmed)` : ''}
                </>
              )}
            </button>
          </div>
        </div>

        {isCounterBusy && !queueLoading && (
          <p
            role="status"
            style={{
              margin: '0.75rem 0 0',
              fontSize: '0.88rem',
              color: '#9a3412',
              fontWeight: 600
            }}
          >
            {activeCounterToken.status === 'SERVING' ? 'Customer Being Served' : 'Counter Busy'}:
            {' '}Token #{activeCounterToken.tokenNumber} ({activeCounterToken.appointmentReference})
            is currently {activeCounterToken.status === 'SERVING' ? 'being served' : 'called'}.
            Complete or cancel this token before calling the next customer.
          </p>
        )}

        {waitingCount === 0 && pendingCount > 0 && !queueLoading && (
          <p
            style={{
              margin: '0.75rem 0 0',
              fontSize: '0.88rem',
              color: 'var(--teal-800)',
              fontWeight: 500
            }}
          >
            {pendingCount} booked {pendingCount === 1 ? 'appointment has' : 'appointments have'} a
            waiting token awaiting staff confirmation. Confirm an appointment below to make its
            token eligible for Call Next.
          </p>
        )}

        {lastUpdated && (
          <p className="queue-last-updated">
            Last synced: {formatDisplayDateTime(lastUpdated)} · Showing queue for{' '}
            <strong>{queueData?.serviceName || 'Selected Service'}</strong> on{' '}
            <strong>{formatDisplayDate(selectedDate)}</strong>
          </p>
        )}
      </section>

      <AlertBanner type="error" message={error} onDismiss={() => setError('')} />
      <AlertBanner
        type="success"
        message={successMessage}
        onDismiss={() => setSuccessMessage('')}
      />

      {servicesLoading || queueLoading ? (
        <div className="center-state">
          <Loader2 size={30} className="spin" style={{ color: 'var(--teal-700)' }} />
          <span>Loading live queue data...</span>
        </div>
      ) : !selectedServiceId ? (
        <section className="card empty-state">
          <Users size={34} style={{ color: 'var(--teal-700)' }} />
          <h2>No Active Services Found</h2>
          <p>
            Ask an administrator to activate at least one service before operating the live queue.
          </p>
        </section>
      ) : (
        <>
          {/* Current Serving Highlight + Queue Counters */}
          <section className="queue-highlight-grid" style={{ marginBottom: '1.25rem' }}>
            <div className="card now-serving-card">
              <div className="now-serving-header">
                <span className="now-serving-pill">
                  <Activity size={14} />
                  {currentServing
                    ? 'Customer Being Served'
                    : activeCounterToken
                      ? 'Counter Busy · Token Called'
                      : 'Current Serving Token'}
                </span>
                {activeCounterToken && (
                  <TokenBadge
                    tokenNumber={activeCounterToken.tokenNumber}
                    tokenStatus={activeCounterToken.status}
                  />
                )}
              </div>

              {currentServing ? (
                <div className="now-serving-body">
                  <div className="now-serving-number">#{currentServing.tokenNumber}</div>
                  <div className="now-serving-meta">
                    <div>
                      <strong>{currentServing.appointmentReference}</strong> · Customer #
                      {currentServing.customerId}
                    </div>
                    <div className="appointment-meta">
                      <span>
                        <Clock size={14} /> {formatDisplayTime(currentServing.preferredTime)}
                      </span>
                      <span>
                        <Calendar size={14} /> {formatDisplayDate(currentServing.appointmentDate)}
                      </span>
                    </div>
                  </div>
                  <div className="now-serving-actions">
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={busyTokenId === currentServing.id}
                      onClick={() => handleStatusTransition(currentServing, 'COMPLETED')}
                    >
                      {busyTokenId === currentServing.id ? (
                        <Loader2 size={14} className="spin" />
                      ) : (
                        <CheckCircle2 size={14} />
                      )}
                      Mark Completed
                    </button>
                    <button
                      type="button"
                      className="btn btn-danger-outline btn-sm"
                      disabled={busyTokenId === currentServing.id}
                      onClick={() => setCancelDialogToken(currentServing)}
                    >
                      <XCircle size={14} />
                      Cancel
                    </button>
                  </div>
                </div>
              ) : activeCounterToken ? (
                <div className="now-serving-body">
                  <div className="now-serving-number">#{activeCounterToken.tokenNumber}</div>
                  <div className="now-serving-meta">
                    <div>
                      <strong>{activeCounterToken.appointmentReference}</strong> · Customer #
                      {activeCounterToken.customerId}
                    </div>
                    <div className="appointment-meta">
                      <span>
                        <Clock size={14} /> {formatDisplayTime(activeCounterToken.preferredTime)}
                      </span>
                      <span>
                        <Calendar size={14} /> {formatDisplayDate(activeCounterToken.appointmentDate)}
                      </span>
                    </div>
                    <p style={{ margin: '0.35rem 0 0', color: 'var(--text-secondary)', fontSize: '0.84rem' }}>
                      Counter occupied. Start serving or cancel this token before calling the next customer.
                    </p>
                  </div>
                  <div className="now-serving-actions">
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      disabled={busyTokenId === activeCounterToken.id}
                      onClick={() => handleStatusTransition(activeCounterToken, 'SERVING')}
                    >
                      {busyTokenId === activeCounterToken.id ? (
                        <Loader2 size={14} className="spin" />
                      ) : (
                        <Play size={14} />
                      )}
                      Start Serving
                    </button>
                    <button
                      type="button"
                      className="btn btn-danger-outline btn-sm"
                      disabled={busyTokenId === activeCounterToken.id}
                      onClick={() => setCancelDialogToken(activeCounterToken)}
                    >
                      <XCircle size={14} />
                      Cancel
                    </button>
                  </div>
                </div>
              ) : (
                <div className="now-serving-empty">
                  <BellRing size={22} style={{ color: 'var(--teal-700)' }} />
                  <div>
                    <strong>Counter Idle</strong>
                    <p style={{ margin: '0.2rem 0 0', color: 'var(--text-secondary)', fontSize: '0.9rem' }}>
                      Use &quot;Call Next Token&quot; above to summon the next confirmed waiting customer.
                    </p>
                  </div>
                </div>
              )}
            </div>

            <div className="card queue-summary-card">
              <h2 className="card-title" style={{ marginBottom: '0.85rem' }}>
                <Hash size={17} />
                Queue Summary
              </h2>
              <div className="queue-kpi-grid">
                <div className="queue-kpi">
                  <span className="queue-kpi-value">{waitingCount}</span>
                  <span className="queue-kpi-label">Eligible Waiting</span>
                </div>
                <div className="queue-kpi">
                  <span className="queue-kpi-value">{pendingCount}</span>
                  <span className="queue-kpi-label">Pending Confirm</span>
                </div>
                <div className="queue-kpi">
                  <span className="queue-kpi-value">{calledCount}</span>
                  <span className="queue-kpi-label">Called</span>
                </div>
                <div className="queue-kpi">
                  <span className="queue-kpi-value">{servingCount}</span>
                  <span className="queue-kpi-label">Serving</span>
                </div>
                <div className="queue-kpi">
                  <span className="queue-kpi-value">{completedCount}</span>
                  <span className="queue-kpi-label">Completed</span>
                </div>
              </div>
            </div>
          </section>

          {/* 5 Separate Status Sections */}
          <div className="queue-sections-stack">
            {QUEUE_SECTIONS.map((section) => {
              const items = queueData?.[section.key] || [];
              return (
                <section key={section.key} className={`card queue-section-card ${section.accentClass}`}>
                  <div className="queue-section-header">
                    <h2 className="card-title" style={{ marginBottom: 0 }}>
                      {section.title}
                    </h2>
                    <span className="queue-count-pill">{items.length}</span>
                  </div>

                  {items.length === 0 ? (
                    <p className="queue-section-empty">{section.emptyText}</p>
                  ) : (
                    <div className="queue-token-list">
                      {items.map((token) => {
                        const isBusy = busyTokenId === token.id;
                        return (
                          <div key={token.id} className="queue-token-row">
                            <div className="queue-token-main">
                              <TokenBadge
                                tokenNumber={token.tokenNumber}
                                tokenStatus={token.status}
                              />
                              <div>
                                <div className="queue-token-ref">
                                  <span>{token.appointmentReference}</span>
                                  <span className={`token-state-chip token-state-${token.status.toLowerCase()}`}>
                                    {formatTokenStatusLabel(token.status)}
                                  </span>
                                  <StatusBadge status={token.appointmentStatus} />
                                </div>
                                <div className="appointment-meta">
                                  <span>
                                    <User size={13} /> Customer #{token.customerId}
                                  </span>
                                  <span>
                                    <Clock size={13} /> {formatDisplayTime(token.preferredTime)}
                                  </span>
                                </div>
                              </div>
                            </div>

                            <div className="appointment-actions">
                              {token.status === 'WAITING' && token.appointmentStatus === 'BOOKED' && (
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={isBusy || confirmingAppointment}
                                  onClick={() => setConfirmDialogToken(token)}
                                >
                                  <CheckCircle2 size={14} />
                                  Confirm
                                </button>
                              )}

                              {token.status === 'CALLED' && (
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={isBusy}
                                  onClick={() => handleStatusTransition(token, 'SERVING')}
                                >
                                  {isBusy ? <Loader2 size={14} className="spin" /> : <Play size={14} />}
                                  Start Serving
                                </button>
                              )}

                              {token.status === 'SERVING' && (
                                <button
                                  type="button"
                                  className="btn btn-primary btn-sm"
                                  disabled={isBusy}
                                  onClick={() => handleStatusTransition(token, 'COMPLETED')}
                                >
                                  {isBusy ? <Loader2 size={14} className="spin" /> : <CheckCircle2 size={14} />}
                                  Mark Completed
                                </button>
                              )}

                              {canCancelToken(token.status) && (
                                <button
                                  type="button"
                                  className="btn btn-danger-outline btn-sm"
                                  disabled={isBusy}
                                  onClick={() => setCancelDialogToken(token)}
                                >
                                  <XCircle size={14} />
                                  Cancel
                                </button>
                              )}

                              <Link
                                to={`/staff/appointments/${token.appointmentId}`}
                                className="btn btn-outline btn-sm"
                              >
                                <Eye size={14} />
                                Details
                              </Link>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </section>
              );
            })}
          </div>

          {/* All Tokens Ordered by Token Number */}
          <section className="card" style={{ marginTop: '1.25rem' }}>
            <div className="queue-section-header">
              <h2 className="card-title" style={{ marginBottom: 0 }}>
                All Tokens in Sequence ({allTokens.length})
              </h2>
            </div>

            {allTokens.length === 0 ? (
              <p className="queue-section-empty">
                No tokens issued for this service and date yet.
              </p>
            ) : (
              <div style={{ overflowX: 'auto' }}>
                <table className="users-table">
                  <thead>
                    <tr>
                      <th>Token #</th>
                      <th>Appointment Ref</th>
                      <th>Customer ID</th>
                      <th>Preferred Time</th>
                      <th>Token Status</th>
                      <th>Appointment Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {allTokens.map((token) => (
                      <tr key={token.id}>
                        <td>
                          <strong>#{token.tokenNumber}</strong>
                        </td>
                        <td>{token.appointmentReference}</td>
                        <td>#{token.customerId}</td>
                        <td>{formatDisplayTime(token.preferredTime)}</td>
                        <td>
                          <span className={`token-state-chip token-state-${token.status.toLowerCase()}`}>
                            {formatTokenStatusLabel(token.status)}
                          </span>
                        </td>
                        <td>
                          <StatusBadge status={token.appointmentStatus} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}

      <ConfirmDialog
        open={Boolean(confirmDialogToken)}
        title="Confirm Appointment?"
        message={
          confirmDialogToken
            ? `Confirm appointment ${confirmDialogToken.appointmentReference} (Customer #${confirmDialogToken.customerId})? Once confirmed, token #${confirmDialogToken.tokenNumber} becomes eligible for Call Next Token.`
            : ''
        }
        confirmLabel="Yes, Confirm Appointment"
        cancelLabel="Back"
        tone="primary"
        busy={confirmingAppointment}
        onConfirm={() => confirmDialogToken && handleConfirmAppointment(confirmDialogToken)}
        onCancel={() => !confirmingAppointment && setConfirmDialogToken(null)}
      />

      <ConfirmDialog
        open={Boolean(cancelDialogToken)}
        title="Cancel Queue Token?"
        message={
          cancelDialogToken
            ? `Cancel token #${cancelDialogToken.tokenNumber} (${cancelDialogToken.appointmentReference})? Cancelled tokens cannot return to the active queue and the linked appointment will also be cancelled.`
            : ''
        }
        confirmLabel="Yes, Cancel Token"
        cancelLabel="Keep Token"
        tone="danger"
        busy={Boolean(busyTokenId)}
        onConfirm={() => cancelDialogToken && handleStatusTransition(cancelDialogToken, 'CANCELLED')}
        onCancel={() => !busyTokenId && setCancelDialogToken(null)}
      />
    </main>
  );
}
