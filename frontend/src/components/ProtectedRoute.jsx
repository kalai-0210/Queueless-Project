import { Navigate } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import { useAuth, getDashboardPathForRole } from '../context/AuthContext';

export default function ProtectedRoute({ children, allowedRoles }) {
  const { user, loading, isAuthenticated } = useAuth();

  if (loading) {
    return (
      <div className="center-state">
        <Loader2 size={28} color="var(--teal-600)" />
        <span>Verifying your session...</span>
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (allowedRoles && !allowedRoles.includes(user.role)) {
    return <Navigate to={getDashboardPathForRole(user.role)} replace />;
  }

  return children;
}
