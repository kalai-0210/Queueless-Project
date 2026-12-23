import { useEffect, useState } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import { Activity, BarChart3, Bell, CalendarCheck2, CalendarPlus, Clock3, Layers, LayoutDashboard, LogOut, Megaphone, ShieldCheck } from 'lucide-react';
import { getUnreadNotificationCount } from '../api/appointmentApi';
import { useAuth, getDashboardPathForRole } from '../context/AuthContext';

export default function Navbar() {
  const { user, isAuthenticated, logout } = useAuth();
  const navigate = useNavigate();
  const [unreadCount, setUnreadCount] = useState(0);

  useEffect(() => {
    if (!isAuthenticated || user?.role !== 'CUSTOMER') {
      setUnreadCount(0);
      return undefined;
    }

    let active = true;
    const fetchUnread = async () => {
      try {
        const res = await getUnreadNotificationCount();
        if (active) {
          setUnreadCount(Number(res?.unreadCount) || 0);
        }
      } catch {
        // Keep last known badge count on transient polling errors
      }
    };

    fetchUnread();
    const intervalId = setInterval(fetchUnread, 15000);
    const handleUpdated = () => fetchUnread();
    window.addEventListener('queueless:notifications-updated', handleUpdated);

    return () => {
      active = false;
      clearInterval(intervalId);
      window.removeEventListener('queueless:notifications-updated', handleUpdated);
    };
  }, [isAuthenticated, user?.role]);

  const handleLogout = async () => {
    await logout();
    navigate('/login');
  };

  return (
    <header className="navbar">
      <div className="navbar-inner">
        <Link
          to={isAuthenticated ? getDashboardPathForRole(user.role) : '/login'}
          className="brand"
        >
          <span className="brand-icon">
            <Clock3 size={20} />
          </span>
          <span>QueueLess</span>
        </Link>

        {isAuthenticated && user?.role === 'CUSTOMER' && (
          <nav className="nav-links" aria-label="Customer navigation">
            <NavLink to="/dashboard/customer" className="nav-link">
              <LayoutDashboard size={15} />
              Dashboard
            </NavLink>
            <NavLink to="/services" className="nav-link">
              <Layers size={15} />
              Browse Services
            </NavLink>
            <NavLink to="/appointments/book" className="nav-link">
              <CalendarPlus size={15} />
              Book Appointment
            </NavLink>
            <NavLink to="/appointments" end className="nav-link">
              <CalendarCheck2 size={15} />
              My Appointments
            </NavLink>
            <NavLink to="/queue" className="nav-link">
              <Activity size={15} />
              Live Queue
            </NavLink>
            <NavLink to="/notifications" className="nav-link">
              <Bell size={15} />
              Notifications
              {unreadCount > 0 && (
                <span className="nav-badge" aria-label={`${unreadCount} unread notifications`}>
                  {unreadCount > 99 ? '99+' : unreadCount}
                </span>
              )}
            </NavLink>
          </nav>
        )}

        {isAuthenticated && user?.role === 'STAFF' && (
          <nav className="nav-links" aria-label="Staff navigation">
            <NavLink to="/dashboard/staff" className="nav-link">
              <LayoutDashboard size={15} />
              Dashboard
            </NavLink>
            <NavLink to="/staff/queue" className="nav-link">
              <Megaphone size={15} />
              Live Queue
            </NavLink>
            <NavLink to="/staff/appointments" className="nav-link">
              <CalendarCheck2 size={15} />
              Appointments
            </NavLink>
          </nav>
        )}

        {isAuthenticated && user?.role === 'ADMIN' && (
          <nav className="nav-links" aria-label="Admin navigation">
            <NavLink to="/dashboard/admin" className="nav-link">
              <LayoutDashboard size={15} />
              Dashboard
            </NavLink>
            <NavLink to="/admin/services" className="nav-link">
              <Layers size={15} />
              Service Management
            </NavLink>
            <NavLink to="/admin/appointments" className="nav-link">
              <CalendarCheck2 size={15} />
              Appointments
            </NavLink>
            <NavLink to="/admin/queue" className="nav-link">
              <Activity size={15} />
              Live Queue
            </NavLink>
            <NavLink to="/admin/analytics" className="nav-link">
              <BarChart3 size={15} />
              Analytics
            </NavLink>
          </nav>
        )}

        <nav className="nav-actions">
          {isAuthenticated ? (
            <>
              <span className="role-badge">
                <ShieldCheck size={14} />
                {user.role}
              </span>
              <span style={{ fontSize: '0.9rem', color: 'var(--text-secondary)' }}>
                {user.name}
              </span>
              <button type="button" className="btn btn-outline" onClick={handleLogout}>
                <LogOut size={16} />
                Logout
              </button>
            </>
          ) : (
            <>
              <Link to="/login" className="btn btn-outline">
                Login
              </Link>
              <Link to="/register" className="btn btn-primary">
                Register
              </Link>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}
