const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PHONE_REGEX = /^[0-9+\-()\s]{7,20}$/;

export function getTodayDateString() {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function validateLoginForm({ email, password }) {
  const errors = {};
  if (!email.trim()) {
    errors.email = 'Email is required.';
  } else if (!EMAIL_REGEX.test(email.trim())) {
    errors.email = 'Enter a valid email address.';
  }

  if (!password) {
    errors.password = 'Password is required.';
  }
  return errors;
}

export function validateRegisterForm({ name, email, phone, password, confirmPassword }) {
  const errors = {};
  if (!name.trim()) {
    errors.name = 'Full name is required.';
  } else if (name.trim().length < 2) {
    errors.name = 'Name must be at least 2 characters.';
  }

  if (!email.trim()) {
    errors.email = 'Email is required.';
  } else if (!EMAIL_REGEX.test(email.trim())) {
    errors.email = 'Enter a valid email address.';
  }

  if (!phone.trim()) {
    errors.phone = 'Phone number is required.';
  } else if (!PHONE_REGEX.test(phone.trim())) {
    errors.phone = 'Phone number must be 7 to 20 digits or + - ( ).';
  }

  if (!password) {
    errors.password = 'Password is required.';
  } else if (password.length < 8) {
    errors.password = 'Password must be at least 8 characters.';
  }

  if (confirmPassword !== password) {
    errors.confirmPassword = 'Passwords do not match.';
  }
  return errors;
}

export function validateProfileForm({ name, phone }) {
  const errors = {};
  if (!name.trim()) {
    errors.name = 'Full name is required.';
  } else if (name.trim().length < 2) {
    errors.name = 'Name must be at least 2 characters.';
  }

  if (!phone.trim()) {
    errors.phone = 'Phone number is required.';
  } else if (!PHONE_REGEX.test(phone.trim())) {
    errors.phone = 'Phone number must be 7 to 20 digits or + - ( ).';
  }
  return errors;
}

export function validateBookingForm({ serviceId, appointmentDate, preferredTime, purpose }) {
  const errors = {};

  if (!serviceId) {
    errors.serviceId = 'Please select a service.';
  }

  const today = getTodayDateString();
  if (!appointmentDate) {
    errors.appointmentDate = 'Appointment date is required.';
  } else if (appointmentDate < today) {
    errors.appointmentDate = 'Appointment date cannot be in the past.';
  }

  if (!preferredTime) {
    errors.preferredTime = 'Preferred time is required.';
  } else if (appointmentDate === today) {
    const now = new Date();
    const currentTime = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
    if (preferredTime < currentTime) {
      errors.preferredTime = 'Preferred time cannot be in the past for today.';
    }
  }

  const trimmedPurpose = purpose.trim();
  if (!trimmedPurpose) {
    errors.purpose = 'Please enter the purpose of your visit.';
  } else if (trimmedPurpose.length < 3) {
    errors.purpose = 'Purpose must be at least 3 characters.';
  } else if (trimmedPurpose.length > 500) {
    errors.purpose = 'Purpose must not exceed 500 characters.';
  }

  return errors;
}

export function validateServiceForm({ name, description, durationMinutes }) {
  const errors = {};

  const trimmedName = name.trim();
  if (!trimmedName) {
    errors.name = 'Service name is required.';
  } else if (trimmedName.length < 2 || trimmedName.length > 120) {
    errors.name = 'Service name must be between 2 and 120 characters.';
  }

  const trimmedDescription = description.trim();
  if (!trimmedDescription) {
    errors.description = 'Service description is required.';
  } else if (trimmedDescription.length < 5 || trimmedDescription.length > 500) {
    errors.description = 'Description must be between 5 and 500 characters.';
  }

  const parsedDuration = Number(durationMinutes);
  if (durationMinutes === '' || durationMinutes === null || durationMinutes === undefined) {
    errors.durationMinutes = 'Duration in minutes is required.';
  } else if (!Number.isInteger(parsedDuration) || parsedDuration <= 0) {
    errors.durationMinutes = 'Duration must be a positive whole number.';
  } else if (parsedDuration < 5 || parsedDuration > 480) {
    errors.durationMinutes = 'Duration must be between 5 and 480 minutes.';
  }

  return errors;
}
