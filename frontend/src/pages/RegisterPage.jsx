import { useState } from 'react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { Lock, Mail, Phone, User, UserPlus } from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import FormField from '../components/FormField';
import { extractErrorMessage } from '../api/httpClient';
import { getDashboardPathForRole, useAuth } from '../context/AuthContext';
import { validateRegisterForm } from '../utils/validation';

export default function RegisterPage() {
  const { user, isAuthenticated, register } = useAuth();
  const navigate = useNavigate();

  const [form, setForm] = useState({
    name: '',
    email: '',
    phone: '',
    password: '',
    confirmPassword: ''
  });
  const [errors, setErrors] = useState({});
  const [serverError, setServerError] = useState('');
  const [submitting, setSubmitting] = useState(false);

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
    const validationErrors = validateRegisterForm(form);
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors);
      return;
    }

    setSubmitting(true);
    setServerError('');
    try {
      await register({
        name: form.name.trim(),
        email: form.email.trim(),
        phone: form.phone.trim(),
        password: form.password
      });
      navigate('/login', {
        replace: true,
        state: {
          registeredMessage: 'Account created successfully! Please sign in with your credentials.'
        }
      });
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
          <span className="role-badge">Customer Registration</span>
          <h1>Create your account</h1>
          <p>Skip waiting rooms by booking appointments and tracking live tokens.</p>
        </div>

        <AlertBanner type="error" message={serverError} />

        <form className="form-stack" onSubmit={handleSubmit} noValidate>
          <FormField
            id="reg-name"
            label="Full Name"
            name="name"
            value={form.name}
            onChange={handleChange}
            placeholder="Aarav Sharma"
            error={errors.name}
            icon={User}
            autoComplete="name"
          />

          <FormField
            id="reg-email"
            label="Email Address"
            type="email"
            name="email"
            value={form.email}
            onChange={handleChange}
            placeholder="aarav@example.com"
            error={errors.email}
            icon={Mail}
            autoComplete="email"
          />

          <FormField
            id="reg-phone"
            label="Phone Number"
            type="tel"
            name="phone"
            value={form.phone}
            onChange={handleChange}
            placeholder="+91 9876543210"
            error={errors.phone}
            icon={Phone}
            autoComplete="tel"
          />

          <FormField
            id="reg-password"
            label="Password"
            type="password"
            name="password"
            value={form.password}
            onChange={handleChange}
            placeholder="Minimum 8 characters"
            error={errors.password}
            icon={Lock}
            autoComplete="new-password"
          />

          <FormField
            id="reg-confirm-password"
            label="Confirm Password"
            type="password"
            name="confirmPassword"
            value={form.confirmPassword}
            onChange={handleChange}
            placeholder="Re-enter your password"
            error={errors.confirmPassword}
            icon={Lock}
            autoComplete="new-password"
          />

          <button type="submit" className="btn btn-primary" disabled={submitting}>
            <UserPlus size={18} />
            {submitting ? 'Creating account...' : 'Create Account'}
          </button>
        </form>

        <p className="auth-footer">
          Already have an account? <Link to="/login">Sign in</Link>
        </p>
      </section>
    </main>
  );
}
