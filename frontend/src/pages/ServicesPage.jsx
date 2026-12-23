import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { CalendarPlus, Clock, Layers, Loader2, RefreshCw } from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import { getActiveServices } from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';

export default function ServicesPage() {
  const [services, setServices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadServices = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await getActiveServices();
      setServices(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadServices();
  }, [loadServices]);

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Available Services</h1>
          <p>Browse active QueueLess service counters and reserve your appointment slot.</p>
        </div>
        <Link to="/appointments" className="btn btn-outline">
          View My Appointments
        </Link>
      </div>

      {error && (
        <div>
          <AlertBanner type="error" message={error} />
          <button type="button" className="btn btn-outline" onClick={loadServices}>
            <RefreshCw size={16} />
            Retry
          </button>
        </div>
      )}

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Loading available services...</span>
        </div>
      ) : !error && services.length === 0 ? (
        <section className="card empty-state">
          <Layers size={34} color="var(--teal-600)" />
          <h2>No active services available</h2>
          <p>There are currently no services open for booking. Please check back later.</p>
          <button type="button" className="btn btn-outline" onClick={loadServices}>
            <RefreshCw size={16} />
            Refresh
          </button>
        </section>
      ) : (
        <section className="grid-3">
          {services.map((service) => (
            <article className="card card-interactive" key={service.id}>
              <div>
                <div
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'flex-start',
                    gap: '0.75rem',
                    marginBottom: '0.65rem'
                  }}
                >
                  <h2 className="card-title" style={{ margin: 0 }}>
                    {service.name}
                  </h2>
                  <span className="meta-pill">
                    <Clock size={14} />
                    {service.durationMinutes} min
                  </span>
                </div>
                <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: '0.93rem', lineHeight: 1.5 }}>
                  {service.description}
                </p>
              </div>

              <div style={{ marginTop: '0.5rem' }}>
                <Link
                  to={`/appointments/book?serviceId=${service.id}`}
                  className="btn btn-primary"
                  style={{ width: '100%' }}
                >
                  <CalendarPlus size={17} />
                  Book Appointment
                </Link>
              </div>
            </article>
          ))}
        </section>
      )}
    </main>
  );
}
