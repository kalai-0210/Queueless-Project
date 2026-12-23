import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  Bell,
  BellOff,
  Check,
  CheckCheck,
  CheckCircle2,
  Clock,
  Eye,
  Loader2,
  Megaphone,
  RefreshCw,
  Ticket,
  XCircle
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import TokenBadge from '../components/TokenBadge';
import {
  getMyNotifications,
  markAllNotificationsAsRead,
  markNotificationAsRead
} from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDateTime } from '../utils/formatters';

const AUTO_REFRESH_MS = 15000;

function getNotificationMeta(type) {
  switch (type) {
    case 'TOKEN_CALLED':
      return {
        label: 'Token Called',
        chipClass: 'token-state-chip token-state-called',
        Icon: Megaphone
      };
    case 'TOKEN_SERVING':
      return {
        label: 'Now Serving',
        chipClass: 'token-state-chip token-state-serving',
        Icon: Activity
      };
    case 'APPOINTMENT_COMPLETED':
      return {
        label: 'Completed',
        chipClass: 'token-state-chip token-state-completed',
        Icon: CheckCircle2
      };
    case 'APPOINTMENT_CANCELLED':
      return {
        label: 'Cancelled',
        chipClass: 'token-state-chip token-state-cancelled',
        Icon: XCircle
      };
    default:
      return {
        label: type || 'Update',
        chipClass: 'token-state-chip token-state-waiting',
        Icon: Bell
      };
  }
}

export default function CustomerNotificationsPage() {
  const [notifications, setNotifications] = useState([]);
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [feedback, setFeedback] = useState({ type: '', message: '' });
  const [busyId, setBusyId] = useState(null);
  const [markingAll, setMarkingAll] = useState(false);

  const isFetchingRef = useRef(false);

  const notifyNavbarBadge = () => {
    window.dispatchEvent(new CustomEvent('queueless:notifications-updated'));
  };

  const loadNotifications = useCallback(
    async ({ silent = false } = {}) => {
      if (silent && isFetchingRef.current) return;
      isFetchingRef.current = true;
      if (!silent) {
        setLoading(true);
      }
      try {
        const data = await getMyNotifications(unreadOnly);
        setNotifications(Array.isArray(data) ? data : []);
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
    [unreadOnly]
  );

  useEffect(() => {
    loadNotifications({ silent: false });
  }, [loadNotifications]);

  useEffect(() => {
    const intervalId = setInterval(() => {
      loadNotifications({ silent: true });
    }, AUTO_REFRESH_MS);
    return () => clearInterval(intervalId);
  }, [loadNotifications]);

  const handleMarkAsRead = async (notification) => {
    setBusyId(notification.id);
    setFeedback({ type: '', message: '' });
    try {
      await markNotificationAsRead(notification.id);
      notifyNavbarBadge();
      await loadNotifications({ silent: true });
    } catch (err) {
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setBusyId(null);
    }
  };

  const handleMarkAllAsRead = async () => {
    setMarkingAll(true);
    setFeedback({ type: '', message: '' });
    try {
      const result = await markAllNotificationsAsRead();
      const count = result?.updatedCount ?? 0;
      setFeedback({
        type: 'success',
        message:
          count > 0
            ? `Marked ${count} unread ${count === 1 ? 'notification' : 'notifications'} as read.`
            : 'All notifications are already marked as read.'
      });
      notifyNavbarBadge();
      await loadNotifications({ silent: true });
    } catch (err) {
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setMarkingAll(false);
    }
  };

  const unreadCountVisible = notifications.filter((n) => !n.isRead).length;

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Notifications</h1>
          <p>
            Stay updated whenever your queue token is called, starts serving, completes, or is cancelled.
          </p>
        </div>

        <div className="section-actions">
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => loadNotifications({ silent: false })}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
          <button
            type="button"
            className="btn btn-primary"
            onClick={handleMarkAllAsRead}
            disabled={markingAll || loading || unreadCountVisible === 0}
          >
            {markingAll ? (
              <Loader2 size={16} className="spin" />
            ) : (
              <CheckCheck size={16} />
            )}
            Mark All Read
          </button>
        </div>
      </div>

      <div className="filter-bar" role="group" aria-label="Filter notifications">
        <button
          type="button"
          className={`filter-pill ${!unreadOnly ? 'active' : ''}`}
          onClick={() => {
            setUnreadOnly(false);
            setFeedback({ type: '', message: '' });
          }}
        >
          All Notifications
        </button>
        <button
          type="button"
          className={`filter-pill ${unreadOnly ? 'active' : ''}`}
          onClick={() => {
            setUnreadOnly(true);
            setFeedback({ type: '', message: '' });
          }}
        >
          Unread Only
        </button>
      </div>

      <AlertBanner type={feedback.type} message={feedback.message} />

      {error && (
        <div style={{ marginBottom: '1rem' }}>
          <AlertBanner type="error" message={error} />
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => loadNotifications({ silent: false })}
          >
            <RefreshCw size={16} />
            Retry
          </button>
        </div>
      )}

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading your notifications...</span>
        </div>
      ) : !error && notifications.length === 0 ? (
        <section className="card empty-state">
          <BellOff size={36} color="var(--teal-600)" />
          <h2>{unreadOnly ? 'No unread notifications' : 'No notifications yet'}</h2>
          <p>
            {unreadOnly
              ? 'You have read all of your notifications.'
              : 'When staff call your token, begin serving, or update an appointment, updates will appear here.'}
          </p>
          <div className="section-actions" style={{ justifyContent: 'center', marginTop: '0.5rem' }}>
            {unreadOnly && (
              <button
                type="button"
                className="btn btn-outline"
                onClick={() => setUnreadOnly(false)}
              >
                Show All Notifications
              </button>
            )}
            <Link to="/queue" className="btn btn-primary">
              <Ticket size={16} />
              Open Live Queue
            </Link>
          </div>
        </section>
      ) : (
        !error && (
          <div className="notification-list">
            {notifications.map((item) => {
              const meta = getNotificationMeta(item.type);
              const Icon = meta.Icon;
              const isBusy = busyId === item.id;
              return (
                <article
                  key={item.id}
                  className={`card notification-card ${item.isRead ? '' : 'notification-unread'}`}
                >
                  <div className="notification-card-top">
                    <div className="notification-title-group">
                      <span className="notification-icon-wrap">
                        <Icon size={18} />
                      </span>
                      <div>
                        <div className="notification-badges-row">
                          <span className={meta.chipClass}>{meta.label}</span>
                          {!item.isRead && (
                            <span className="notification-new-dot">Unread</span>
                          )}
                          {item.tokenNumber && (
                            <TokenBadge tokenNumber={item.tokenNumber} />
                          )}
                        </div>
                        <h2 className="notification-title">{item.title}</h2>
                      </div>
                    </div>

                    <span className="notification-time">
                      <Clock size={13} />
                      {formatDisplayDateTime(item.createdAt)}
                    </span>
                  </div>

                  <p className="notification-message">{item.message}</p>

                  <div className="notification-card-footer">
                    <span className="notification-meta-text">
                      <strong>{item.serviceName}</strong> · Ref: {item.appointmentReference}
                      {item.isRead && item.readAt
                        ? ` · Read ${formatDisplayDateTime(item.readAt)}`
                        : ''}
                    </span>

                    <div className="appointment-actions">
                      {!item.isRead && (
                        <button
                          type="button"
                          className="btn btn-outline btn-sm"
                          onClick={() => handleMarkAsRead(item)}
                          disabled={isBusy}
                        >
                          {isBusy ? (
                            <Loader2 size={14} className="spin" />
                          ) : (
                            <Check size={14} />
                          )}
                          Mark as Read
                        </button>
                      )}
                      <Link
                        to={`/appointments/${item.appointmentId}`}
                        className="btn btn-outline btn-sm"
                      >
                        <Eye size={14} />
                        Appointment
                      </Link>
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )
      )}
    </main>
  );
}
