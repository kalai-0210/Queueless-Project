import { useState } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { Lock, LogIn, Mail } from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import FormField from '../components/FormField';
import { extractErrorMessage } from '../api/httpClient';
import { getDashboardPathForRole, useAuth } from '../context/AuthContext';
import { validateLoginForm } from '../utils/validation';

export default function LoginPage() {
  const { user, isAuthenticated, login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const [form, setForm] = useState({ email: '', password: '' });
  const [errors, setErrors] = useState({});
  const [serverError, setServerError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const registrationNotice = location.state?.registeredMessage || '';

  if (isAuthenticated && user) {
    return <Navigate to={getDashboardPathForRole(user.role)} replace />;
  }

  const handleChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
    setErrors((prev) => ({ ...prev, [name]: '' }));
    setServerError('');
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const validationErrors = validateLoginForm(form);
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors);
      return;
    }

    setSubmitting(true);
    setServerError('');
    try {
      const loggedInUser = await login({
        email: form.email.trim(),
        password: form.password
      });
      navigate(getDashboardPathForRole(loggedInUser.role), { replace: true });
    } catch (err) {
      setServerError(extractErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <main className="auth-page">
      <section className="auth-card">
        <div className="auth-header">
          <span className="role-badge">QueueLess Access</span>
          <h1>Welcome back</h1>
          <p>Sign in to manage appointments and live queue tokens.</p>
        </div>

        <AlertBanner type="success" message={registrationNotice} />
        <AlertBanner type="error" message={serverError} />

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <FormField
            id="login-email"
            label="Email Address"
            type="email"
            name="email"
            value={form.email}
            onChange={handleChange}
            placeholder="you@example.com"
            error={errors.email}
            icon={Mail}
            autoComplete="email"
          />

          <FormField
            id="login-password"
            label="Password"
            type="password"
            name="password"
            value={form.password}
            onChange={handleChange}
            placeholder="Enter your password"
            error={errors.password}
            icon={Lock}
            autoComplete="current-password"
          />

          <button type="submit" className="btn btn-primary" disabled={submitting}>
            <LogIn size={18} />
            {submitting ? 'Signing in...' : 'Sign In'}
          </button>
        </form>

        <p className="auth-footer">
          New to QueueLess? <Link to="/register">Create a customer account</Link>
        </p>
      </section>
    </main>
  );
}
