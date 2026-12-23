import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  BarChart3,
  Bell,
  CalendarClock,
  CalendarPlus,
  CheckSquare,
  Clock,
  Layers,
  ListChecks,
  Megaphone,
  Phone,
  Save,
  Shield,
  User as UserIcon,
  Users
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import FormField from '../components/FormField';
import TokenBadge from '../components/TokenBadge';
import { getAllUsers } from '../api/authApi';
import { getStaffCurrentServing } from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { useAuth } from '../context/AuthContext';
import { formatDisplayTime } from '../utils/formatters';
import { getTodayDateString, validateProfileForm } from '../utils/validation';

const ROLE_MODULES = {
  CUSTOMER: [
    {
      title: 'Browse Available Services',
      description: 'Explore active services, durations, and choose what you need.',
      phase: 'Live in Phase 2',
      to: '/services',
      cta: 'Browse Services',
      icon: Layers
    },
    {
      title: 'Book an Appointment',
      description: 'Pick a service, date, and preferred time to reserve your slot.',
      phase: 'Live in Phase 2',
      to: '/appointments/book',
      cta: 'Book Appointment',
      icon: CalendarPlus
    },
    {
      title: 'My Appointments',
      description: 'View booking references, statuses, or cancel eligible appointments.',
      phase: 'Live in Phase 2',
      to: '/appointments',
      cta: 'View Appointments',
      icon: ListChecks
    },
    {
      title: 'Live Queue Tracker',
      description: 'Track your token status, waiting tokens ahead, and currently serving token.',
      phase: 'Live in Phase 3',
      to: '/queue',
      cta: 'Track Live Queue',
      icon: Activity
    },
    {
      title: 'Notifications',
      description: 'Check updates when your token is called, starts serving, completes, or cancels.',
      phase: 'Live in Phase 3',
      to: '/notifications',
      cta: 'View Notifications',
      icon: Bell
    }
  ],
  STAFF: [
    {
      title: 'Live Queue Management',
      description: 'View waiting customers by service, call the next token, and advance Serving status.',
      phase: 'Live in Phase 3',
      to: '/staff/queue',
      cta: 'Open Live Queue',
      icon: Megaphone
    },
    {
      title: 'Manage Appointments',
      description: 'View scheduled appointments, confirm bookings, mark completed, or cancel.',
      phase: 'Live in Phase 2',
      to: '/staff/appointments',
      cta: 'Open Appointments Desk',
      icon: ListChecks
    }
  ],
  ADMIN: [
    {
      title: 'Service Catalog Management',
      description: 'Add, edit, activate, or deactivate bookable QueueLess services.',
      phase: 'Live in Phase 2',
      to: '/admin/services',
      cta: 'Manage Services',
      icon: Layers
    },
    {
      title: 'Appointments Management',
      description: 'Monitor all customer appointments, filter schedules, and update statuses.',
      phase: 'Live in Phase 2',
      to: '/admin/appointments',
      cta: 'Monitor Appointments',
      icon: ListChecks
    },
    {
      title: 'Live Queue Monitoring',
      description: 'Monitor waiting, called, serving, completed, and cancelled token counts across services.',
      phase: 'Live in Phase 3',
      to: '/admin/queue',
      cta: 'Monitor Live Queue',
      icon: Activity
    },
    {
      title: 'Analytics & Reports',
      description: 'View appointment trends, service performance, and token completion reports.',
      phase: 'Live in Phase 3',
      to: '/admin/analytics',
      cta: 'Open Analytics',
      icon: BarChart3
    }
  ]
};

export default function DashboardPlaceholderPage({ portalTitle }) {
  const { user, updateProfile } = useAuth();
  const [profileForm, setProfileForm] = useState({
    name: user?.name || '',
    phone: user?.phone || ''
  });
  const [errors, setErrors] = useState({});
  const [statusBanner, setStatusBanner] = useState({ type: '', message: '' });
  const [saving, setSaving] = useState(false);

  const [usersList, setUsersList] = useState([]);
  const [usersError, setUsersError] = useState('');

  const [servingTokens, setServingTokens] = useState([]);
  const [servingLoading, setServingLoading] = useState(false);
  const [servingError, setServingError] = useState('');

  useEffect(() => {
    setProfileForm({
      name: user?.name || '',
      phone: user?.phone || ''
    });
  }, [user]);

  useEffect(() => {
    if (user?.role !== 'ADMIN') return;
    let active = true;
    getAllUsers()
      .then((data) => {
        if (active) setUsersList(data);
      })
      .catch((err) => {
        if (active) setUsersError(extractErrorMessage(err));
      });
    return () => {
      active = false;
    };
  }, [user?.role]);

  useEffect(() => {
    if (user?.role !== 'STAFF') return undefined;
    let active = true;

    const loadServing = async (showSpinner) => {
      if (showSpinner && active) setServingLoading(true);
      try {
        const data = await getStaffCurrentServing(getTodayDateString());
        if (active) {
          setServingTokens(Array.isArray(data) ? data : []);
          setServingError('');
        }
      } catch (err) {
        if (active) setServingError(extractErrorMessage(err));
      } finally {
        if (showSpinner && active) setServingLoading(false);
      }
    };

    loadServing(true);
    const intervalId = setInterval(() => loadServing(false), 15000);
    return () => {
      active = false;
      clearInterval(intervalId);
    };
  }, [user?.role]);

  const handleProfileChange = (e) => {
    const { name, value } = e.target;
    setProfileForm((prev) => ({ ...prev, [name]: value }));
    setErrors((prev) => ({ ...prev, [name]: '' }));
    setStatusBanner({ type: '', message: '' });
  };

  const handleProfileSave = async (e) => {
    e.preventDefault();
    const validationErrors = validateProfileForm(profileForm);
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors);
      return;
    }

    setSaving(true);
    setStatusBanner({ type: '', message: '' });
    try {
      await updateProfile({
        name: profileForm.name.trim(),
        phone: profileForm.phone.trim()
      });
      setStatusBanner({ type: 'success', message: 'Profile updated successfully.' });
    } catch (err) {
      setStatusBanner({ type: 'error', message: extractErrorMessage(err) });
    } finally {
      setSaving(false);
    }
  };

  const modules = ROLE_MODULES[user?.role] || ROLE_MODULES.CUSTOMER;

  return (
    <main className="dashboard-container">
      <section className="hero-banner">
        <div>
          <h1>{portalTitle || `${user?.role} Dashboard`}</h1>
          <p>
            Welcome, <strong>{user?.name}</strong>.{' '}
            {user?.role === 'CUSTOMER'
              ? 'Browse available services, book appointments, and manage your reservations.'
              : 'Authentication and gateway routing are active.'}
          </p>
        </div>
        <span className="role-badge" style={{ background: '#ffffff', color: 'var(--teal-900)' }}>
          <Shield size={14} />
          Role: {user?.role}
        </span>
      </section>

      <div className="grid-2">
        <article className="card">
          <h2 className="card-title">
            <UserIcon size={18} />
            Authenticated Account
          </h2>
          <div className="detail-list">
            <div className="detail-row">
              <span className="detail-label">User ID</span>
              <span className="detail-value">#{user?.id}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Full Name</span>
              <span className="detail-value">{user?.name}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Email</span>
              <span className="detail-value">{user?.email}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">Phone</span>
              <span className="detail-value">{user?.phone}</span>
            </div>
            <div className="detail-row" style={{ borderBottom: 'none' }}>
              <span className="detail-label">Session Storage</span>
              <span className="detail-value">HttpOnly JWT Cookie</span>
            </div>
          </div>
        </article>

        <article className="card">
          <h2 className="card-title">
            <CheckSquare size={18} />
            Update Basic Profile
          </h2>
          <AlertBanner type={statusBanner.type} message={statusBanner.message} />
          <form className="form-stack" onSubmit={handleProfileSave} noValidate>
            <FormField
              id="profile-name"
              label="Full Name"
              name="name"
              value={profileForm.name}
              onChange={handleProfileChange}
              error={errors.name}
              icon={UserIcon}
            />
            <FormField
              id="profile-phone"
              label="Phone Number"
              name="phone"
              value={profileForm.phone}
              onChange={handleProfileChange}
              error={errors.phone}
              icon={Phone}
            />
            <button type="submit" className="btn btn-primary" disabled={saving}>
              <Save size={16} />
              {saving ? 'Saving...' : 'Save Changes'}
            </button>
          </form>
        </article>
      </div>

      <section className="grid-3">
        {modules.map((item) => {
          const IconComponent = item.icon || CalendarClock;
          return (
            <article className="card card-interactive" key={item.title}>
              <div>
                <h3 className="card-title">
                  <IconComponent size={18} />
                  {item.title}
                </h3>
                <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: '0.92rem' }}>
                  {item.description}
                </p>
              </div>
              <div>
                {item.to ? (
                  <Link to={item.to} className="btn btn-primary" style={{ width: '100%' }}>
                    {item.cta}
                  </Link>
                ) : (
                  <span className="phase-tag">{item.phase}</span>
                )}
              </div>
            </article>
          );
        })}
      </section>

      {user?.role === 'STAFF' && (
        <section className="card staff-serving-banner" style={{ marginTop: '1.25rem' }}>
          <div className="queue-section-header">
            <h2 className="card-title" style={{ marginBottom: 0 }}>
              <Activity size={18} />
              Current Serving Tokens (Today)
            </h2>
            <Link to="/staff/queue" className="btn btn-primary btn-sm">
              <Megaphone size={14} />
              Manage Live Queue
            </Link>
          </div>

          <AlertBanner type="error" message={servingError} onDismiss={() => setServingError('')} />

          {servingLoading ? (
            <p style={{ margin: '0.5rem 0 0', color: 'var(--text-secondary)', fontSize: '0.92rem' }}>
              Checking active serving counters...
            </p>
          ) : servingTokens.length === 0 ? (
            <p style={{ margin: '0.5rem 0 0', color: 'var(--text-secondary)', fontSize: '0.92rem' }}>
              No tokens are currently marked as Serving today. Open the Live Queue to call the next waiting token.
            </p>
          ) : (
            <div className="serving-dashboard-grid">
              {servingTokens.map((token) => (
                <div key={token.id} className="serving-dashboard-item">
                  <TokenBadge tokenNumber={token.tokenNumber} tokenStatus={token.status} />
                  <div className="serving-dashboard-details">
                    <strong>{token.serviceName}</strong>
                    <span>
                      {token.appointmentReference} · Customer #{token.customerId}
                    </span>
                    <span className="serving-dashboard-time">
                      <Clock size={12} /> {formatDisplayTime(token.preferredTime)}
                    </span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      )}

      {user?.role === 'CUSTOMER' && (
        <section className="card staff-serving-banner" style={{ marginTop: '1.25rem' }}>
          <div className="queue-section-header">
            <h2 className="card-title" style={{ marginBottom: 0 }}>
              <Activity size={18} />
              Live Queue Tokens
            </h2>
            <Link to="/queue" className="btn btn-primary btn-sm">
              <Activity size={14} />
              Open Live Queue Tracker
            </Link>
          </div>
          <p style={{ margin: 0, color: 'var(--text-secondary)', fontSize: '0.92rem' }}>
            Every booked appointment automatically receives a queue token. Track how many waiting tokens are ahead of yours and which token is currently serving.
          </p>
        </section>
      )}

      {user?.role === 'ADMIN' && (
        <section className="card" style={{ marginTop: '1.25rem' }}>
          <h2 className="card-title">
            <Users size={18} />
            Registered Users (Admin Endpoint Verification)
          </h2>
          <AlertBanner type="error" message={usersError} />
          {usersList.length > 0 && (
            <div style={{ overflowX: 'auto' }}>
              <table className="users-table">
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Name</th>
                    <th>Email</th>
                    <th>Phone</th>
                    <th>Role</th>
                  </tr>
                </thead>
                <tbody>
                  {usersList.map((u) => (
                    <tr key={u.id}>
                      <td>#{u.id}</td>
                      <td>{u.name}</td>
                      <td>{u.email}</td>
                      <td>{u.phone}</td>
                      <td>
                        <span className="role-badge">{u.role}</span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}
    </main>
  );
}
