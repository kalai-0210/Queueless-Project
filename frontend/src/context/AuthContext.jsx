import { createContext, useContext, useEffect, useState } from 'react';
import { getMyProfile, loginUser, logoutUser, registerUser, updateMyProfile } from '../api/authApi';

const AuthContext = createContext(null);

const ROLE_DASHBOARD_MAP = {
  CUSTOMER: '/dashboard/customer',
  STAFF: '/dashboard/staff',
  ADMIN: '/dashboard/admin'
};

export function getDashboardPathForRole(role) {
  return ROLE_DASHBOARD_MAP[role] || '/dashboard/customer';
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    const bootstrapSession = async () => {
      try {
        const profile = await getMyProfile();
        if (active) {
          setUser(profile);
        }
      } catch {
        if (active) {
          setUser(null);
        }
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    };

    bootstrapSession();
    return () => {
      active = false;
    };
  }, []);

  const login = async (credentials) => {
    const authData = await loginUser(credentials);
    setUser(authData.user);
    return authData.user;
  };

  const register = async (payload) => {
    return registerUser(payload);
  };

  const updateProfile = async (payload) => {
    const updated = await updateMyProfile(payload);
    setUser(updated);
    return updated;
  };

  const logout = async () => {
    try {
      await logoutUser();
    } finally {
      setUser(null);
    }
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        isAuthenticated: Boolean(user),
        login,
        register,
        updateProfile,
        logout
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside an AuthProvider');
  }
  return context;
}
