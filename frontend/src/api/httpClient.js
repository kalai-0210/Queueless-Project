import axios from 'axios';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';

/**
 * Shared Axios instance configured to communicate through the API Gateway.
 * Uses `withCredentials: true` so the browser automatically sends the HttpOnly JWT cookie.
 */
const httpClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json'
  }
});

export function extractErrorMessage(error) {
  const status = error?.response?.status;
  const data = error?.response?.data;
  if (data?.validationErrors) {
    const firstError = Object.values(data.validationErrors)[0];
    if (firstError) return firstError;
  }
  if (data?.message) {
    return data.message;
  }
  if (status === 401) {
    return 'Your session has expired or you are not signed in. Please log in again.';
  }
  if (status === 403) {
    return 'You do not have permission to perform this action.';
  }
  if (status === 404) {
    return 'The requested record was not found.';
  }
  if (status >= 500) {
    return 'Server error occurred while contacting the service. Please try again shortly.';
  }
  if (error?.message === 'Network Error') {
    return 'Cannot reach the API Gateway. Please ensure backend services are running.';
  }
  return 'Something went wrong. Please try again.';
}

export function extractValidationErrors(error) {
  const validationErrors = error?.response?.data?.validationErrors;
  return validationErrors && typeof validationErrors === 'object' ? validationErrors : {};
}

export default httpClient;
