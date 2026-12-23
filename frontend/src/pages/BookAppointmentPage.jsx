import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Calendar, CalendarCheck2, Clock, Loader2 } from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import FormField from '../components/FormField';
import StatusBadge from '../components/StatusBadge';
import TokenBadge from '../components/TokenBadge';
import { bookAppointment, getActiveServiceById, getActiveServices } from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDate, formatDisplayTime } from '../utils/formatters';
import { getTodayDateString, validateBookingForm } from '../utils/validation';

export default function BookAppointmentPage() {
  const [searchParams] = useSearchParams();
  const initialServiceId = searchParams.get('serviceId') || '';

  const [services, setServices] = useState([]);
  const [loadingServices, setLoadingServices] = useState(true);
  const [loadError, setLoadError] = useState('');

  const [form, setForm] = useState({
    serviceId: initialServiceId,
    appointmentDate: getTodayDateString(),
    preferredTime: '',
    purpose: ''
  });
  const [errors, setErrors] = useState({});
  const [submitError, setSubmitError] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [bookedAppointment, setBookedAppointment] = useState(null);

  useEffect(() => {
    let active = true;

    const loadBookingData = async () => {
      setLoadingServices(true);
      setLoadError('');
      try {
        const list = await getActiveServices();
        if (!active) return;

        const safeList = Array.isArray(list) ? list : [];
        setServices(safeList);

        if (initialServiceId) {
          try {
            const selected = await getActiveServiceById(initialServiceId);
            if (active && selected?.id) {
              setForm((prev) => ({ ...prev, serviceId: String(selected.id) }));
            }
          } catch {
            if (active) {
              setForm((prev) => ({ ...prev, serviceId: '' }));
              setLoadError('The pre-selected service is unavailable or inactive. Please choose another service.');
            }
          }
        }
      } catch (err) {
        if (active) {
          setLoadError(extractErrorMessage(err));
        }
      } finally {
        if (active) {
          setLoadingServices(false);
        }
      }
    };

    loadBookingData();
    return () => {
      active = false;
    };
  }, [initialServiceId]);

  const selectedService = services.find((svc) => String(svc.id) === String(form.serviceId));

  const handleChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
    setErrors((prev) => ({ ...prev, [name]: '' }));
    setSubmitError('');
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const validationErrors = validateBookingForm(form);
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors);
      return;
    }

    setSubmitting(true);
    setSubmitError('');
    try {
      const created = await bookAppointment({
        serviceId: Number(form.serviceId),
        appointmentDate: form.appointmentDate,
        preferredTime: form.preferredTime,
        purpose: form.purpose.trim()
      });
      setBookedAppointment(created);
      setForm((prev) => ({ ...prev, preferredTime: '', purpose: '' }));
    } catch (err) {
      setSubmitError(extractErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Book an Appointment</h1>
          <p>Choose an active service, pick your date and time, and receive an instant reference.</p>
        </div>
        <Link to="/services" className="btn btn-outline">
          <ArrowLeft size={16} />
          Browse Services
        </Link>
      </div>

      {loadingServices ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading booking form...</span>
        </div>
      ) : (
        <div className="grid-2">
          <section className="card">
            <h2 className="card-title">
              <CalendarCheck2 size={19} />
              Appointment Details
            </h2>

            <AlertBanner type="error" message={loadError} />
            <AlertBanner type="error" message={submitError} />

            {bookedAppointment && (
              <div className="alert alert-success" role="status" style={{ flexDirection: 'column', gap: '0.55rem' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem', flexWrap: 'wrap' }}>
                  <strong>Appointment booked successfully!</strong>
                  <TokenBadge
                    tokenNumber={bookedAppointment.tokenNumber}
                    tokenStatus={bookedAppointment.tokenStatus}
                    showStatus
                  />
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.55rem', flexWrap: 'wrap', fontSize: '0.88rem' }}>
                  <span>Reference:</span>
                  <span className="appointment-ref">{bookedAppointment.appointmentReference}</span>
                  <StatusBadge status={bookedAppointment.status} />
                </div>
                <div style={{ fontSize: '0.88rem' }}>
                  {bookedAppointment.serviceName} on {formatDisplayDate(bookedAppointment.appointmentDate)} at{' '}
                  {formatDisplayTime(bookedAppointment.preferredTime)}
                </div>
                <div className="section-actions" style={{ marginTop: '0.25rem' }}>
                  <Link to={`/appointments/${bookedAppointment.id}`} className="btn btn-primary">
                    View Details
                  </Link>
                  <Link to="/appointments" className="btn btn-outline">
                    My Appointments
                  </Link>
                </div>
              </div>
            )}

            <form className="form-stack" onSubmit={handleSubmit} noValidate>
              <div className="field-group">
                <label className="field-label" htmlFor="booking-service">
                  Service
                </label>
                <select
                  id="booking-service"
                  name="serviceId"
                  value={form.serviceId}
                  onChange={handleChange}
                  className={`field-select ${errors.serviceId ? 'has-error' : ''}`}
                >
                  <option value="">-- Select an active service --</option>
                  {services.map((service) => (
                    <option key={service.id} value={service.id}>
                      {service.name} ({service.durationMinutes} min)
                    </option>
                  ))}
                </select>
                {errors.serviceId && <span className="field-error">{errors.serviceId}</span>}
              </div>

              <FormField
                id="booking-date"
                label="Appointment Date"
                type="date"
                name="appointmentDate"
                value={form.appointmentDate}
                onChange={handleChange}
                error={errors.appointmentDate}
                icon={Calendar}
                min={getTodayDateString()}
              />

              <FormField
                id="booking-time"
                label="Preferred Time"
                type="time"
                name="preferredTime"
                value={form.preferredTime}
                onChange={handleChange}
                error={errors.preferredTime}
                icon={Clock}
              />

              <div className="field-group">
                <label className="field-label" htmlFor="booking-purpose">
                  Purpose of Visit
                </label>
                <textarea
                  id="booking-purpose"
                  name="purpose"
                  value={form.purpose}
                  onChange={handleChange}
                  placeholder="Briefly describe what you need help with (3 to 500 characters)"
                  maxLength={500}
                  className={`field-textarea ${errors.purpose ? 'has-error' : ''}`}
                />
                {errors.purpose && <span className="field-error">{errors.purpose}</span>}
              </div>

              <button
                type="submit"
                className="btn btn-primary"
                disabled={submitting || services.length === 0}
              >
                <CalendarCheck2 size={18} />
                {submitting ? 'Booking Appointment...' : 'Confirm Booking'}
              </button>
            </form>
          </section>

          <aside className="card" style={{ alignSelf: 'start' }}>
            <h2 className="card-title">Booking Summary</h2>
            {selectedService ? (
              <div className="detail-list">
                <div className="detail-row">
                  <span className="detail-label">Selected Service</span>
                  <span className="detail-value">{selectedService.name}</span>
                </div>
                <div className="detail-row">
                  <span className="detail-label">Estimated Duration</span>
                  <span className="detail-value">{selectedService.durationMinutes} minutes</span>
                </div>
                <div className="detail-row">
                  <span className="detail-label">Date</span>
                  <span className="detail-value">{formatDisplayDate(form.appointmentDate)}</span>
                </div>
                <div className="detail-row">
                  <span className="detail-label">Preferred Time</span>
                  <span className="detail-value">{formatDisplayTime(form.preferredTime)}</span>
                </div>
                <div className="detail-row" style={{ borderBottom: 'none' }}>
                  <span className="detail-label">Initial Status</span>
                  <span className="detail-value">
                    <StatusBadge status="BOOKED" />
                  </span>
                </div>
                <p style={{ margin: '0.5rem 0 0', fontSize: '0.88rem', color: 'var(--text-secondary)' }}>
                  {selectedService.description}
                </p>
              </div>
            ) : (
              <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: '0.93rem' }}>
                Select a service on the left to review its estimated duration and details before booking.
              </p>
            )}
          </aside>
        </div>
      )}
    </main>
  );
}
