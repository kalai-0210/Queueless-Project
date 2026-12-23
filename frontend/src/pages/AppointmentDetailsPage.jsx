import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft,
  Calendar,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  FileText,
  Loader2,
  User,
  XCircle
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import ConfirmDialog from '../components/ConfirmDialog';
import StatusBadge from '../components/StatusBadge';
import TokenBadge from '../components/TokenBadge';
import {
  cancelAppointment,
  getAppointmentById,
  updateStaffAppointmentStatus
} from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { useAuth } from '../context/AuthContext';
import {
  formatDisplayDate,
  formatDisplayDateTime,
  formatDisplayTime,
  isCancellableStatus
} from '../utils/formatters';

const STAFF_ACTION_COPY = {
  CONFIRMED: {
    title: 'Confirm Appointment?',
    confirmLabel: 'Yes, Confirm',
    tone: 'primary',
    verb: 'confirmed'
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

export default function AppointmentDetailsPage() {
  const { id } = useParams();
  const { user } = useAuth();
  const isStaff = user?.role === 'STAFF';
  const isAdmin = user?.role === 'ADMIN';
  const isOperator = isStaff || isAdmin;

  const [appointment, setAppointment] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [feedback, setFeedback] = useState({ type: '', message: '' });

  const [pendingStatus, setPendingStatus] = useState(null);
  const [updating, setUpdating] = useState(false);

  const loadAppointment = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await getAppointmentById(id);
      setAppointment(data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    loadAppointment();
  }, [loadAppointment]);

  const handleConfirmAction = async () => {
    if (!appointment || !pendingStatus) return;
    setUpdating(true);
    setFeedback({ type: '', message: '' });
    try {
      const updated = isOperator
        ? await updateStaffAppointmentStatus(appointment.id, pendingStatus)
        : await cancelAppointment(appointment.id);

      setAppointment(updated);
      const verb = isOperator ? STAFF_ACTION_COPY[pendingStatus]?.verb : 'cancelled';
      setPendingStatus(null);
      setFeedback({
        type: 'success',
        message: `Appointment ${updated.appointmentReference} was ${verb} successfully.`
      });
    } catch (err) {
      setPendingStatus(null);
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setUpdating(false);
    }
  };

  const backPath = isAdmin
    ? '/admin/appointments'
    : isStaff
      ? '/staff/appointments'
      : '/appointments';
  const backLabel = isAdmin
    ? 'Back to Admin Appointments'
    : isStaff
      ? 'Back to Staff Appointments'
      : 'Back to My Appointments';
  const dialogCopy = pendingStatus ? STAFF_ACTION_COPY[pendingStatus] : null;

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Appointment Details</h1>
          <p>
            {isOperator
              ? 'Inspect appointment details and manage customer booking status.'
              : 'Review your reservation details and current appointment status.'}
          </p>
        </div>
        <Link to={backPath} className="btn btn-outline">
          <ArrowLeft size={16} />
          {backLabel}
        </Link>
      </div>

      <AlertBanner type={feedback.type} message={feedback.message} />
      <AlertBanner type="error" message={error} />

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading appointment details...</span>
        </div>
      ) : appointment ? (
        <section className="card">
          <div
            style={{
              display: 'flex',
              flexWrap: 'wrap',
              justifyContent: 'space-between',
              alignItems: 'center',
              gap: '1rem',
              marginBottom: '1.25rem'
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: '0.75rem', flexWrap: 'wrap' }}>
              <span className="appointment-ref">
                #{appointment.id} · {appointment.appointmentReference}
              </span>
              <TokenBadge
                tokenNumber={appointment.tokenNumber}
                tokenStatus={appointment.tokenStatus}
                showStatus
              />
              <StatusBadge status={appointment.status} />
            </div>

            <div className="section-actions">
              {isOperator && appointment.status === 'BOOKED' && (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => setPendingStatus('CONFIRMED')}
                >
                  <CheckCircle2 size={17} />
                  Confirm Appointment
                </button>
              )}

              {isOperator && appointment.status === 'CONFIRMED' && (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => setPendingStatus('COMPLETED')}
                >
                  <ClipboardCheck size={17} />
                  Mark Completed
                </button>
              )}

              {isCancellableStatus(appointment.status) &&
                appointment.tokenStatus !== 'COMPLETED' &&
                appointment.tokenStatus !== 'CANCELLED' && (
                <button
                  type="button"
                  className="btn btn-danger-outline"
                  onClick={() => setPendingStatus('CANCELLED')}
                >
                  <XCircle size={17} />
                  Cancel Appointment
                </button>
              )}
            </div>
          </div>

          <div className="detail-list">
            {isOperator && (
              <div className="detail-row">
                <span className="detail-label">
                  <User size={14} style={{ verticalAlign: 'middle', marginRight: 6 }} />
                  Customer ID
                </span>
                <span className="detail-value">#{appointment.customerId}</span>
              </div>
            )}
            <div className="detail-row">
              <span className="detail-label">Service</span>
              <span className="detail-value">{appointment.serviceName}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Queue Token</span>
              <span className="detail-value">
                {appointment.tokenNumber ? `#${appointment.tokenNumber}` : 'Not assigned'}
              </span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Token Status</span>
              <span className="detail-value">
                {appointment.tokenStatus || 'N/A'}
              </span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Duration</span>
              <span className="detail-value">{appointment.serviceDurationMinutes} minutes</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">
                <Calendar size={14} style={{ verticalAlign: 'middle', marginRight: 6 }} />
                Appointment Date
              </span>
              <span className="detail-value">{formatDisplayDate(appointment.appointmentDate)}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">
                <Clock size={14} style={{ verticalAlign: 'middle', marginRight: 6 }} />
                Preferred Time
              </span>
              <span className="detail-value">{formatDisplayTime(appointment.preferredTime)}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">
                <FileText size={14} style={{ verticalAlign: 'middle', marginRight: 6 }} />
                Purpose
              </span>
              <span className="detail-value" style={{ maxWidth: '60%', textAlign: 'right' }}>
                {appointment.purpose}
              </span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Booked On</span>
              <span className="detail-value">{formatDisplayDateTime(appointment.createdAt)}</span>
            </div>
            <div className="detail-row" style={{ borderBottom: 'none' }}>
              <span className="detail-label">Last Updated</span>
              <span className="detail-value">{formatDisplayDateTime(appointment.updatedAt)}</span>
            </div>
          </div>
        </section>
      ) : null}

      <ConfirmDialog
        open={Boolean(pendingStatus && dialogCopy)}
        title={dialogCopy?.title || 'Confirm Action?'}
        message={
          appointment && pendingStatus
            ? pendingStatus === 'CANCELLED'
              ? `Are you sure you want to cancel appointment ${appointment.appointmentReference}? This action cannot be undone.`
              : `Are you sure you want to update appointment ${appointment.appointmentReference} to ${pendingStatus}?`
            : ''
        }
        confirmLabel={dialogCopy?.confirmLabel || 'Confirm'}
        cancelLabel={pendingStatus === 'CANCELLED' && !isOperator ? 'Keep Appointment' : 'Back'}
        tone={dialogCopy?.tone || 'danger'}
        busy={updating}
        onConfirm={handleConfirmAction}
        onCancel={() => setPendingStatus(null)}
      />
    </main>
  );
}
