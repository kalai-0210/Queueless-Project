import httpClient from './httpClient';

export const registerUser = async (payload) => {
  const { data } = await httpClient.post('/api/auth/register', payload);
  return data;
};

export const loginUser = async (payload) => {
  const { data } = await httpClient.post('/api/auth/login', payload);
  return data;
};

export const logoutUser = async () => {
  const { data } = await httpClient.post('/api/auth/logout');
  return data;
};

export const getMyProfile = async () => {
  const { data } = await httpClient.get('/api/users/me');
  return data;
};

export const updateMyProfile = async (payload) => {
  const { data } = await httpClient.put('/api/users/me', payload);
  return data;
};

export const getAllUsers = async () => {
  const { data } = await httpClient.get('/api/users');
  return data;
};
