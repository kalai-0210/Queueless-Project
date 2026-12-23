import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import Navbar from './components/Navbar';
import ProtectedRoute from './components/ProtectedRoute';
import { AuthProvider, getDashboardPathForRole, useAuth } from './context/AuthContext';
import AdminAppointmentsPage from './pages/AdminAppointmentsPage';
import AdminAnalyticsPage from './pages/AdminAnalyticsPage';
import AdminLiveQueuePage from './pages/AdminLiveQueuePage';
import AdminServicesPage from './pages/AdminServicesPage';
import AppointmentDetailsPage from './pages/AppointmentDetailsPage';
import BookAppointmentPage from './pages/BookAppointmentPage';
import CustomerLiveQueuePage from './pages/CustomerLiveQueuePage';
import CustomerNotificationsPage from './pages/CustomerNotificationsPage';
import DashboardPlaceholderPage from './pages/DashboardPlaceholderPage';
import LoginPage from './pages/LoginPage';
import MyAppointmentsPage from './pages/MyAppointmentsPage';
import RegisterPage from './pages/RegisterPage';
import ServicesPage from './pages/ServicesPage';
import StaffAppointmentsPage from './pages/StaffAppointmentsPage';
import StaffLiveQueuePage from './pages/StaffLiveQueuePage';

function RootRedirect() {
  const { user, loading, isAuthenticated } = useAuth();
  if (loading) return null;
  if (isAuthenticated && user) {
    return <Navigate to={getDashboardPathForRole(user.role)} replace />;
  }
  return <Navigate to="/login" replace />;
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Navbar />
        <Routes>
          <Route path="/" element={<RootRedirect />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />

          <Route
            path="/dashboard"
            element={
              <ProtectedRoute>
                <RootRedirect />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/customer"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <DashboardPlaceholderPage portalTitle="Customer Portal" />
              </ProtectedRoute>
            }
          />
          <Route
            path="/services"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <ServicesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/appointments/book"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <BookAppointmentPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/appointments"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <MyAppointmentsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/appointments/:id"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <AppointmentDetailsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/queue"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <CustomerLiveQueuePage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/notifications"
            element={
              <ProtectedRoute allowedRoles={['CUSTOMER']}>
                <CustomerNotificationsPage />
              </ProtectedRoute>
            }
          />

          <Route
            path="/dashboard/staff"
            element={
              <ProtectedRoute allowedRoles={['STAFF']}>
                <DashboardPlaceholderPage portalTitle="Staff Counter Portal" />
              </ProtectedRoute>
            }
          />
          <Route
            path="/staff/queue"
            element={
              <ProtectedRoute allowedRoles={['STAFF']}>
                <StaffLiveQueuePage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/staff/appointments"
            element={
              <ProtectedRoute allowedRoles={['STAFF']}>
                <StaffAppointmentsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/staff/appointments/:id"
            element={
              <ProtectedRoute allowedRoles={['STAFF']}>
                <AppointmentDetailsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/admin"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <DashboardPlaceholderPage portalTitle="Admin Control Center" />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/services"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <AdminServicesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/appointments"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <AdminAppointmentsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/appointments/:id"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <AppointmentDetailsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/queue"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <AdminLiveQueuePage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/analytics"
            element={
              <ProtectedRoute allowedRoles={['ADMIN']}>
                <AdminAnalyticsPage />
              </ProtectedRoute>
            }
          />

          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  );
}
