import { AlertCircle, CheckCircle2 } from 'lucide-react';

export default function AlertBanner({ type = 'error', message }) {
  if (!message) return null;

  const isSuccess = type === 'success';
  const Icon = isSuccess ? CheckCircle2 : AlertCircle;

  return (
    <div className={`alert ${isSuccess ? 'alert-success' : 'alert-error'}`} role="alert">
      <Icon size={18} style={{ flexShrink: 0, marginTop: 2 }} />
      <span>{message}</span>
    </div>
  );
}
