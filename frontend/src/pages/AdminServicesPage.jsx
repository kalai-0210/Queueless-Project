import { useCallback, useEffect, useState } from 'react';
import {
  Clock,
  Layers,
  Loader2,
  Pencil,
  PlusCircle,
  Power,
  RefreshCw,
  Save,
  X
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import ConfirmDialog from '../components/ConfirmDialog';
import FormField from '../components/FormField';
import {
  createService,
  getAdminServices,
  updateService,
  updateServiceStatus
} from '../api/appointmentApi';
import { extractErrorMessage, extractValidationErrors } from '../api/httpClient';
import { formatDisplayDateTime } from '../utils/formatters';
import { validateServiceForm } from '../utils/validation';

const INITIAL_FORM = {
  name: '',
  description: '',
  durationMinutes: '15'
};

export default function AdminServicesPage() {
  const [services, setServices] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');

  const [form, setForm] = useState(INITIAL_FORM);
  const [editingService, setEditingService] = useState(null);
  const [formErrors, setFormErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);

  const [feedback, setFeedback] = useState({ type: '', message: '' });
  const [pendingStatusTarget, setPendingStatusTarget] = useState(null);
  const [updatingStatus, setUpdatingStatus] = useState(false);

  const loadServices = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const data = await getAdminServices();
      setServices(Array.isArray(data) ? data : []);
    } catch (err) {
      setLoadError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadServices();
  }, [loadServices]);

  const handleFieldChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
    setFormErrors((prev) => ({ ...prev, [name]: '' }));
    setFeedback({ type: '', message: '' });
  };

  const handleStartEdit = (service) => {
    setEditingService(service);
    setForm({
      name: service.name || '',
      description: service.description || '',
      durationMinutes: String(service.durationMinutes ?? 15)
    });
    setFormErrors({});
    setFeedback({ type: '', message: '' });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const handleCancelEdit = () => {
    setEditingService(null);
    setForm(INITIAL_FORM);
    setFormErrors({});
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const validationErrors = validateServiceForm(form);
    if (Object.keys(validationErrors).length > 0) {
      setFormErrors(validationErrors);
      return;
    }

    setSubmitting(true);
    setFeedback({ type: '', message: '' });

    const payload = {
      name: form.name.trim(),
      description: form.description.trim(),
      durationMinutes: Number(form.durationMinutes)
    };

    try {
      if (editingService) {
        const updated = await updateService(editingService.id, payload);
        setFeedback({
          type: 'success',
          message: `Service "${updated.name}" (#${updated.id}) updated successfully.`
        });
        setEditingService(null);
      } else {
        const created = await createService(payload);
        setFeedback({
          type: 'success',
          message: `Service "${created.name}" (#${created.id}) created successfully.`
        });
      }

      setForm(INITIAL_FORM);
      setFormErrors({});
      await loadServices();
    } catch (err) {
      const backendFieldErrors = extractValidationErrors(err);
      if (Object.keys(backendFieldErrors).length > 0) {
        setFormErrors(backendFieldErrors);
      }
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmStatusToggle = async () => {
    if (!pendingStatusTarget) return;
    const nextActive = !pendingStatusTarget.isActive;
    setUpdatingStatus(true);
    setFeedback({ type: '', message: '' });
    try {
      const updated = await updateServiceStatus(pendingStatusTarget.id, nextActive);
      setFeedback({
        type: 'success',
        message: `Service "${updated.name}" is now ${updated.isActive ? 'Active' : 'Inactive'}.`
      });
      setPendingStatusTarget(null);
      await loadServices();
    } catch (err) {
      setPendingStatusTarget(null);
      setFeedback({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setUpdatingStatus(false);
    }
  };

  const activeCount = services.filter((svc) => svc.isActive).length;
  const inactiveCount = services.length - activeCount;

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Admin Service Management</h1>
          <p>Create, update, and activate or deactivate QueueLess service offerings.</p>
        </div>
        <div className="section-actions">
          <span className="meta-pill">Total: {services.length}</span>
          <span className="meta-pill">Active: {activeCount}</span>
          <span className="meta-pill">Inactive: {inactiveCount}</span>
          <button
            type="button"
            className="btn btn-outline"
            onClick={loadServices}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
        </div>
      </div>

      <AlertBanner type={feedback.type} message={feedback.message} />

      <section className="card" style={{ marginBottom: '1.5rem' }}>
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            gap: '1rem',
            marginBottom: '1rem',
            flexWrap: 'wrap'
          }}
        >
          <h2 className="card-title" style={{ margin: 0 }}>
            {editingService ? <Pencil size={18} /> : <PlusCircle size={18} />}
            {editingService
              ? `Edit Service #${editingService.id}: ${editingService.name}`
              : 'Add New Service'}
          </h2>
          {editingService && (
            <button type="button" className="btn btn-outline btn-sm" onClick={handleCancelEdit}>
              <X size={15} />
              Cancel Edit
            </button>
          )}
        </div>

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <div className="grid-2">
            <FormField
              id="service-name"
              label="Service Name"
              name="name"
              value={form.name}
              onChange={handleFieldChange}
              placeholder="e.g., Doctor Consultation"
              error={formErrors.name}
              icon={Layers}
              maxLength={120}
            />

            <FormField
              id="service-duration"
              label="Duration (minutes)"
              type="number"
              name="durationMinutes"
              value={form.durationMinutes}
              onChange={handleFieldChange}
              placeholder="15"
              error={formErrors.durationMinutes}
              icon={Clock}
              min={5}
              max={480}
              step={1}
            />
          </div>

          <div className="field-group">
            <label className="field-label" htmlFor="service-description">
              Description
            </label>
            <textarea
              id="service-description"
              name="description"
              value={form.description}
              onChange={handleFieldChange}
              placeholder="Describe what this service counter handles (5 to 500 characters)"
              maxLength={500}
              className={`field-textarea ${formErrors.description ? 'has-error' : ''}`}
            />
            {formErrors.description && <span className="field-error">{formErrors.description}</span>}
          </div>

          <div className="section-actions">
            <button type="submit" className="btn btn-primary" disabled={submitting}>
              {editingService ? <Save size={17} /> : <PlusCircle size={17} />}
              {submitting
                ? editingService
                  ? 'Saving Changes...'
                  : 'Creating Service...'
                : editingService
                  ? 'Update Service'
                  : 'Create Service'}
            </button>
            {editingService && (
              <button
                type="button"
                className="btn btn-outline"
                onClick={handleCancelEdit}
                disabled={submitting}
              >
                Cancel
              </button>
            )}
          </div>
        </form>
      </section>

      <section className="card">
        <h2 className="card-title">
          <Layers size={18} />
          All Services (Active & Inactive)
        </h2>

        {loadError && (
          <div>
            <AlertBanner type="error" message={loadError} />
            <button type="button" className="btn btn-outline" onClick={loadServices}>
              <RefreshCw size={16} />
              Retry
            </button>
          </div>
        )}

        {loading ? (
          <div className="center-state" style={{ minHeight: '220px' }}>
            <Loader2 size={28} color="var(--teal-600)" className="spin" />
            <span>Loading services catalog...</span>
          </div>
        ) : !loadError && services.length === 0 ? (
          <div className="empty-state">
            <Layers size={32} color="var(--teal-600)" />
            <h3>No services configured yet</h3>
            <p>Use the Add New Service form above to create the first QueueLess service.</p>
          </div>
        ) : !loadError ? (
          <div style={{ overflowX: 'auto' }}>
            <table className="users-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Service Name</th>
                  <th>Description</th>
                  <th>Duration</th>
                  <th>Status</th>
                  <th>Created</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {services.map((service) => (
                  <tr key={service.id}>
                    <td>#{service.id}</td>
                    <td style={{ fontWeight: 600 }}>{service.name}</td>
                    <td style={{ maxWidth: '320px', color: 'var(--text-secondary)' }}>
                      {service.description}
                    </td>
                    <td>{service.durationMinutes} min</td>
                    <td>
                      <span
                        className={`status-badge ${
                          service.isActive ? 'status-active' : 'status-inactive'
                        }`}
                      >
                        {service.isActive ? 'Active' : 'Inactive'}
                      </span>
                    </td>
                    <td style={{ whiteSpace: 'nowrap', color: 'var(--text-secondary)' }}>
                      {formatDisplayDateTime(service.createdAt)}
                    </td>
                    <td>
                      <div className="table-actions">
                        <button
                          type="button"
                          className="btn btn-outline btn-sm"
                          onClick={() => handleStartEdit(service)}
                        >
                          <Pencil size={14} />
                          Edit
                        </button>
                        <button
                          type="button"
                          className={`btn btn-sm ${
                            service.isActive ? 'btn-danger-outline' : 'btn-primary'
                          }`}
                          onClick={() => setPendingStatusTarget(service)}
                        >
                          <Power size={14} />
                          {service.isActive ? 'Deactivate' : 'Activate'}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : null}
      </section>

      <ConfirmDialog
        open={Boolean(pendingStatusTarget)}
        title={
          pendingStatusTarget?.isActive ? 'Deactivate Service?' : 'Activate Service?'
        }
        message={
          pendingStatusTarget
            ? pendingStatusTarget.isActive
              ? `Deactivating "${pendingStatusTarget.name}" will hide it from customers and prevent new bookings until reactivated.`
              : `Activating "${pendingStatusTarget.name}" will make it visible to customers for appointment bookings.`
            : ''
        }
        confirmLabel={
          pendingStatusTarget?.isActive ? 'Yes, Deactivate' : 'Yes, Activate'
        }
        cancelLabel="Cancel"
        tone={pendingStatusTarget?.isActive ? 'danger' : 'primary'}
        busy={updatingStatus}
        onConfirm={handleConfirmStatusToggle}
        onCancel={() => setPendingStatusTarget(null)}
      />
    </main>
  );
}
