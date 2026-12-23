import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Calendar, CalendarPlus, Clock, Eye, Loader2, RefreshCw, XCircle } from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import ConfirmDialog from '../components/ConfirmDialog';
import StatusBadge from '../components/StatusBadge';
import TokenBadge from '../components/TokenBadge';
import { cancelAppointment, getMyAppointments } from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import {
  formatDisplayDate,
  formatDisplayDateTime,
  formatDisplayTime,
  isCancellableStatus
} from '../utils/formatters';

const STATUS_FILTERS = ['ALL', 'BOOKED', 'CONFIRMED', 'CANCELLED', 'COMPLETED'];

export default function MyAppointmentsPage() {
  const [appointments, setAppointments] = useState([]);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [feedback, setFeedback] = useState({ type: '', message: '' });

  const [pendingCancel, setPendingCancel] = useState(null);
  const [cancelling, setCancelling] = useState(false);

  const loadAppointments = useCallback(async (selectedStatus = statusFilter) => {
    setLoading(true);
    setError('');
    try {
      const filterParam = selectedStatus === 'ALL' ? undefined : selectedStatus;
      const data = await getMyAppointments(filterParam);
      setAppointments(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  useEffect(() => {
    loadAppointments(statusFilter);
  }, [loadAppointments, statusFilter]);

  const handleConfirmCancel = async () => {
    if (!pendingCancel) return;
    setCancelling(true);
    setFeedback({ type: '', message: '' });
    try {
      const updated = await cancelAppointment(pendingCancel.id);
      setFeedback({
        type: 'success',
        message: `Appointment ${updated.appointmentReference} has been cancelled.`
      });
      setPendingCancel(null);
      await loadAppointments(statusFilter);
    } catch (err) {
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
      setPendingCancel(null);
    } finally {
      setCancelling(false);
    }
  };

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>My Appointments</h1>
          <p>Track your upcoming bookings, check statuses, or cancel eligible appointments.</p>
        </div>
        <div className="section-actions">
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => loadAppointments(statusFilter)}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
          <Link to="/appointments/book" className="btn btn-primary">
            <CalendarPlus size={17} />
            Book Appointment
          </Link>
        </div>
      </div>

      <div className="filter-bar" role="group" aria-label="Filter appointments by status">
        {STATUS_FILTERS.map((status) => (
          <button
            key={status}
            type="button"
            className={`filter-pill ${statusFilter === status ? 'active' : ''}`}
            onClick={() => {
              setStatusFilter(status);
              setFeedback({ type: '', message: '' });
            }}
          >
            {status === 'ALL' ? 'All Statuses' : status}
          </button>
        ))}
      </div>

      <AlertBanner type={feedback.type} message={feedback.message} />
      <AlertBanner type="error" message={error} />

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading your appointments...</span>
        </div>
      ) : !error && appointments.length === 0 ? (
        <section className="card empty-state">
          <Calendar size={34} color="var(--teal-600)" />
          <h2>No appointments found</h2>
          <p>
            {statusFilter === 'ALL'
              ? 'You have not booked any appointments yet.'
              : `You have no ${statusFilter.toLowerCase()} appointments.`}
          </p>
          <Link to="/services" className="btn btn-primary">
            Browse Available Services
          </Link>
        </section>
      ) : (
        <section className="appointments-list">
          {appointments.map((appt) => (
            <article className="card appointment-card" key={appt.id}>
              <div style={{ flex: '1 1 320px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.65rem', flexWrap: 'wrap' }}>
                  <span className="appointment-ref">{appt.appointmentReference}</span>
                  <TokenBadge
                    tokenNumber={appt.tokenNumber}
                    tokenStatus={appt.tokenStatus}
                    showStatus
                  />
                  <StatusBadge status={appt.status} />
                </div>

                <h2 className="card-title" style={{ marginTop: '0.7rem', marginBottom: '0.3rem' }}>
                  {appt.serviceName} ({appt.serviceDurationMinutes} min)
                </h2>

                <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: '0.92rem' }}>
                  <strong>Purpose:</strong> {appt.purpose}
                </p>

                <div className="appointment-meta">
                  <span className="appointment-meta-item">
                    <Calendar size={15} />
                    {formatDisplayDate(appt.appointmentDate)}
                  </span>
                  <span className="appointment-meta-item">
                    <Clock size={15} />
                    {formatDisplayTime(appt.preferredTime)}
                  </span>
                  <span className="appointment-meta-item">
                    Booked: {formatDisplayDateTime(appt.createdAt)}
                  </span>
                </div>
              </div>

              <div className="section-actions">
                <Link to={`/appointments/${appt.id}`} className="btn btn-outline">
                  <Eye size={16} />
                  Details
                </Link>
                {isCancellableStatus(appt.status) &&
                  appt.tokenStatus !== 'COMPLETED' &&
                  appt.tokenStatus !== 'CANCELLED' && (
                  <button
                    type="button"
                    className="btn btn-danger-outline"
                    onClick={() => setPendingCancel(appt)}
                  >
                    <XCircle size={16} />
                    Cancel
                  </button>
                )}
              </div>
            </article>
          ))}
        </section>
      )}

      <ConfirmDialog
        open={Boolean(pendingCancel)}
        title="Cancel Appointment?"
        message={
          pendingCancel
            ? `Are you sure you want to cancel appointment ${pendingCancel.appointmentReference} (${pendingCancel.serviceName} on ${formatDisplayDate(pendingCancel.appointmentDate)})?`
            : ''
        }
        confirmLabel="Yes, Cancel Appointment"
        cancelLabel="Keep Appointment"
        busy={cancelling}
        onConfirm={handleConfirmCancel}
        onCancel={() => setPendingCancel(null)}
      />
    </main>
  );
}
