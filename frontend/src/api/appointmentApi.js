import httpClient from './httpClient';

export const getActiveServices = async () => {
  const { data } = await httpClient.get('/api/services');
  return data;
};

export const getActiveServiceById = async (id) => {
  const { data } = await httpClient.get(`/api/services/${id}`);
  return data;
};

export const getAdminServices = async () => {
  const { data } = await httpClient.get('/api/admin/services');
  return data;
};

export const createService = async (payload) => {
  const { data } = await httpClient.post('/api/services', payload);
  return data;
};

export const updateService = async (id, payload) => {
  const { data } = await httpClient.put(`/api/services/${id}`, payload);
  return data;
};

export const updateServiceStatus = async (id, isActive) => {
  const { data } = await httpClient.patch(`/api/services/${id}/status`, { isActive });
  return data;
};

export const bookAppointment = async (payload) => {
  const { data } = await httpClient.post('/api/appointments', payload);
  return data;
};

export const getMyAppointments = async (status) => {
  const params = status ? { status } : undefined;
  const { data } = await httpClient.get('/api/appointments/my', { params });
  return data;
};

export const getAppointmentById = async (id) => {
  const { data } = await httpClient.get(`/api/appointments/${id}`);
  return data;
};

export const cancelAppointment = async (id) => {
  const { data } = await httpClient.patch(`/api/appointments/${id}/cancel`);
  return data;
};

export const getStaffAppointments = async ({ date, status, serviceId } = {}) => {
  const params = {};
  if (date) params.date = date;
  if (status) params.status = status;
  if (serviceId) params.serviceId = serviceId;
  const { data } = await httpClient.get('/api/staff/appointments', { params });
  return data;
};

export const getAdminAppointments = async ({ date, status, serviceId } = {}) => {
  const params = {};
  if (date) params.date = date;
  if (status) params.status = status;
  if (serviceId) params.serviceId = serviceId;
  const { data } = await httpClient.get('/api/admin/appointments', { params });
  return data;
};

export const updateStaffAppointmentStatus = async (id, status) => {
  const { data } = await httpClient.patch(`/api/staff/appointments/${id}/status`, { status });
  return data;
};

export const getStaffQueue = async (serviceId, date) => {
  const { data } = await httpClient.get('/api/staff/queue', {
    params: { serviceId, date }
  });
  return data;
};

export const getStaffCurrentServing = async (date) => {
  const params = {};
  if (date) params.date = date;
  const { data } = await httpClient.get('/api/staff/queue/serving', { params });
  return data;
};

export const callNextQueueToken = async (serviceId, date) => {
  const { data } = await httpClient.post('/api/staff/queue/call-next', { serviceId, date });
  return data;
};

export const updateStaffTokenStatus = async (tokenId, status) => {
  const { data } = await httpClient.patch(`/api/staff/queue/tokens/${tokenId}/status`, { status });
  return data;
};

export const getMyLiveQueue = async () => {
  const { data } = await httpClient.get('/api/appointments/my/queue');
  return data;
};

export const getAppointmentLiveQueue = async (appointmentId) => {
  const { data } = await httpClient.get(`/api/appointments/${appointmentId}/queue`);
  return data;
};

export const getAdminQueueSummary = async ({ date, serviceId } = {}) => {
  const params = {};
  if (date) params.date = date;
  if (serviceId) params.serviceId = serviceId;
  const { data } = await httpClient.get('/api/admin/queue/summary', { params });
  return data;
};

export const getAdminQueueTokens = async ({ date, serviceId } = {}) => {
  const params = {};
  if (date) params.date = date;
  if (serviceId) params.serviceId = serviceId;
  const { data } = await httpClient.get('/api/admin/queue/tokens', { params });
  return data;
};

export const getAdminAnalyticsReports = async ({ startDate, endDate, serviceId } = {}) => {
  const params = {};
  if (startDate) params.startDate = startDate;
  if (endDate) params.endDate = endDate;
  if (serviceId) params.serviceId = serviceId;
  const { data } = await httpClient.get('/api/admin/analytics/reports', { params });
  return data;
};

export const getMyNotifications = async (unreadOnly = false) => {
  const { data } = await httpClient.get('/api/notifications/my', {
    params: { unreadOnly }
  });
  return data;
};

export const getUnreadNotificationCount = async () => {
  const { data } = await httpClient.get('/api/notifications/unread-count');
  return data;
};

export const markNotificationAsRead = async (id) => {
  const { data } = await httpClient.patch(`/api/notifications/${id}/read`);
  return data;
};

export const markAllNotificationsAsRead = async () => {
  const { data } = await httpClient.patch('/api/notifications/read-all');
  return data;
};
