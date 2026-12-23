import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Calendar,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Eye,
  FilterX,
  Loader2,
  RefreshCw,
  User,
  XCircle
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import ConfirmDialog from '../components/ConfirmDialog';
import StatusBadge from '../components/StatusBadge';
import TokenBadge from '../components/TokenBadge';
import {
  getActiveServices,
  getStaffAppointments,
  updateStaffAppointmentStatus
} from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDate, formatDisplayTime } from '../utils/formatters';
import { getTodayDateString } from '../utils/validation';

const STATUS_OPTIONS = ['ALL', 'BOOKED', 'CONFIRMED', 'CANCELLED', 'COMPLETED'];

const ACTION_DIALOG_COPY = {
  CONFIRMED: {
    title: 'Confirm Appointment?',
    confirmLabel: 'Yes, Confirm',
    tone: 'primary',
    verb: 'confirmed and is now eligible for Live Queue calling'
  },
  COMPLETED: {
    title: 'Mark Appointment Completed?',
    confirmLabel: 'Yes, Mark Completed',
    tone: 'primary',
    verb: 'marked as completed'
  },
  CANCELLED: {
    title: 'Cancel Appointment?',
    confirmLabel: 'Yes, Cancel Appointment',
    tone: 'danger',
    verb: 'cancelled'
  }
};

export default function StaffAppointmentsPage() {
  const [appointments, setAppointments] = useState([]);
  const [services, setServices] = useState([]);

  const [dateFilter, setDateFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [serviceFilter, setServiceFilter] = useState('');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [feedback, setFeedback] = useState({ type: '', message: '' });

  const [pendingAction, setPendingAction] = useState(null);
  const [updatingStatus, setUpdatingStatus] = useState(false);

  useEffect(() => {
    let active = true;
    getActiveServices()
      .then((data) => {
        if (active) setServices(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        // Service filter options are supplementary; appointment loading reports API errors
      });
    return () => {
      active = false;
    };
  }, []);

  const loadAppointments = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await getStaffAppointments({
        date: dateFilter || undefined,
        status: statusFilter === 'ALL' ? undefined : statusFilter,
        serviceId: serviceFilter || undefined
      });
      setAppointments(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [dateFilter, statusFilter, serviceFilter]);

  useEffect(() => {
    loadAppointments();
  }, [loadAppointments]);

  const handleConfirmAction = async () => {
    if (!pendingAction) return;
    const { appointment, targetStatus } = pendingAction;
    const meta = ACTION_DIALOG_COPY[targetStatus];

    setUpdatingStatus(true);
    setFeedback({ type: '', message: '' });
    try {
      const updated = await updateStaffAppointmentStatus(appointment.id, targetStatus);
      setFeedback({
        type: 'success',
        message: `Appointment ${updated.appointmentReference} has been ${meta.verb}.`
      });
      setPendingAction(null);
      await loadAppointments();
    } catch (err) {
      setPendingAction(null);
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setUpdatingStatus(false);
    }
  };

  const resetFilters = () => {
    setDateFilter('');
    setStatusFilter('ALL');
    setServiceFilter('');
    setFeedback({ type: '', message: '' });
  };

  const hasFilters = Boolean(dateFilter || statusFilter !== 'ALL' || serviceFilter);
  const dialogMeta = pendingAction ? ACTION_DIALOG_COPY[pendingAction.targetStatus] : null;

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Staff Appointments Desk</h1>
          <p>Review customer bookings, confirm arrivals, mark completed visits, or cancel appointments.</p>
        </div>
        <div className="section-actions">
          <button
            type="button"
            className={`btn ${statusFilter === 'BOOKED' ? 'btn-primary' : 'btn-outline'}`}
            onClick={() =>
              setStatusFilter((prev) => (prev === 'BOOKED' ? 'ALL' : 'BOOKED'))
            }
          >
            <CheckCircle2 size={16} />
            Awaiting Confirmation
          </button>
          <button
            type="button"
            className="btn btn-outline"
            onClick={() => setDateFilter(getTodayDateString())}
          >
            <Calendar size={16} />
            Today
          </button>
          <button
            type="button"
            className="btn btn-outline"
            onClick={loadAppointments}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
        </div>
      </div>

      <section className="card" style={{ marginBottom: '1.25rem' }}>
        <div className="filter-grid">
          <div className="field-group">
            <label className="field-label" htmlFor="staff-filter-date">
              Appointment Date
            </label>
            <input
              id="staff-filter-date"
              type="date"
              value={dateFilter}
              onChange={(e) => {
                setDateFilter(e.target.value);
                setFeedback({ type: '', message: '' });
              }}
              className="field-select"
            />
          </div>

          <div className="field-group">
            <label className="field-label" htmlFor="staff-filter-status">
              Status
            </label>
            <select
              id="staff-filter-status"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value);
                setFeedback({ type: '', message: '' });
              }}
              className="field-select"
            >
              {STATUS_OPTIONS.map((status) => (
                <option key={status} value={status}>
                  {status === 'ALL' ? 'All Statuses' : status}
                </option>
              ))}
            </select>
          </div>

          <div className="field-group">
            <label className="field-label" htmlFor="staff-filter-service">
              Service
            </label>
            <select
              id="staff-filter-service"
              value={serviceFilter}
              onChange={(e) => {
                setServiceFilter(e.target.value);
                setFeedback({ type: '', message: '' });
              }}
              className="field-select"
            >
              <option value="">All Services</option>
              {services.map((service) => (
                <option key={service.id} value={service.id}>
                  {service.name}
                </option>
              ))}
            </select>
          </div>
        </div>

        {hasFilters && (
          <div style={{ marginTop: '0.85rem' }}>
            <button type="button" className="btn btn-outline btn-sm" onClick={resetFilters}>
              <FilterX size={14} />
              Clear Filters
            </button>
          </div>
        )}
      </section>

      <AlertBanner type={feedback.type} message={feedback.message} />

      {error && (
        <div style={{ marginBottom: '1rem' }}>
          <AlertBanner type="error" message={error} />
          <button type="button" className="btn btn-outline" onClick={loadAppointments}>
            <RefreshCw size={16} />
            Retry
          </button>
        </div>
      )}

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading scheduled appointments...</span>
        </div>
      ) : !error && appointments.length === 0 ? (
        <section className="card empty-state">
          <Calendar size={34} color="var(--teal-600)" />
          <h2>No matching appointments</h2>
          <p>
            {hasFilters
              ? 'No appointments match your selected date, status, or service filters.'
              : 'There are currently no booked appointments in the system.'}
          </p>
          {hasFilters && (
            <button type="button" className="btn btn-primary" onClick={resetFilters}>
              Reset Filters
            </button>
          )}
        </section>
      ) : !error ? (
        <section className="appointments-list">
          {appointments.map((appt) => (
            <article className="card appointment-card" key={appt.id}>
              <div style={{ flex: '1 1 340px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.65rem', flexWrap: 'wrap' }}>
                  <span className="appointment-ref">{appt.appointmentReference}</span>
                  <TokenBadge tokenNumber={appt.tokenNumber} tokenStatus={appt.tokenStatus} showStatus />
                  <StatusBadge status={appt.status} />
                  <span className="meta-pill">
                    <User size={13} />
                    Customer #{appt.customerId}
                  </span>
                </div>

                <h2 className="card-title" style={{ marginTop: '0.7rem', marginBottom: '0.3rem' }}>
                  {appt.serviceName} ({appt.serviceDurationMinutes} min)
                </h2>

                <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: '0.92rem' }}>
                  <strong>Purpose:</strong> {appt.purpose}
                </p>

                {appt.status === 'BOOKED' && (
                  <p
                    style={{
                      margin: '0.45rem 0 0',
                      fontSize: '0.84rem',
                      color: 'var(--teal-800)',
                      fontWeight: 500
                    }}
                  >
                    Awaiting staff confirmation before token #{appt.tokenNumber || '---'} can be
                    called via Call Next.
                  </p>
                )}

                <div className="appointment-meta">
                  <span className="appointment-meta-item">
                    <Calendar size={15} />
                    {formatDisplayDate(appt.appointmentDate)}
                  </span>
                  <span className="appointment-meta-item">
                    <Clock size={15} />
                    {formatDisplayTime(appt.preferredTime)}
                  </span>
                </div>
              </div>

              <div className="section-actions">
                <Link to={`/staff/appointments/${appt.id}`} className="btn btn-outline btn-sm">
                  <Eye size={15} />
                  Details
                </Link>

                {appt.status === 'BOOKED' && (
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => setPendingAction({ appointment: appt, targetStatus: 'CONFIRMED' })}
                  >
                    <CheckCircle2 size={15} />
                    Confirm
                  </button>
                )}

                {appt.status === 'CONFIRMED' && (
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => setPendingAction({ appointment: appt, targetStatus: 'COMPLETED' })}
                  >
                    <ClipboardCheck size={15} />
                    Complete
                  </button>
                )}

                {(appt.status === 'BOOKED' || appt.status === 'CONFIRMED') && (
                  <button
                    type="button"
                    className="btn btn-danger-outline btn-sm"
                    onClick={() => setPendingAction({ appointment: appt, targetStatus: 'CANCELLED' })}
                  >
                    <XCircle size={15} />
                    Cancel
                  </button>
                )}
              </div>
            </article>
          ))}
        </section>
      ) : null}

      <ConfirmDialog
        open={Boolean(pendingAction && dialogMeta)}
        title={dialogMeta?.title || 'Update Status?'}
        message={
          pendingAction
            ? `Are you sure you want to update appointment ${pendingAction.appointment.appointmentReference} (Customer #${pendingAction.appointment.customerId}) to ${pendingAction.targetStatus}?`
            : ''
        }
        confirmLabel={dialogMeta?.confirmLabel || 'Confirm'}
        cancelLabel="Back"
        tone={dialogMeta?.tone || 'primary'}
        busy={updatingStatus}
        onConfirm={handleConfirmAction}
        onCancel={() => setPendingAction(null)}
      />
    </main>
  );
}
