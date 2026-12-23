const STATUS_CONFIG = {
  BOOKED: { label: 'Booked', className: 'status-booked' },
  CONFIRMED: { label: 'Confirmed', className: 'status-confirmed' },
  CANCELLED: { label: 'Cancelled', className: 'status-cancelled' },
  COMPLETED: { label: 'Completed', className: 'status-completed' }
};

export default function StatusBadge({ status }) {
  const config = STATUS_CONFIG[status] || {
    label: status || 'Unknown',
    className: 'status-booked'
  };

  return <span className={`status-badge ${config.className}`}>{config.label}</span>;
}
