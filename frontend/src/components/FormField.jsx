export default function FormField({
  id,
  label,
  type = 'text',
  name,
  value,
  onChange,
  placeholder,
  error,
  icon: Icon,
  autoComplete,
  ...inputProps
}) {
  return (
    <div className="field-group">
      <label className="field-label" htmlFor={id}>
        {label}
      </label>
      <div className="input-wrapper">
        {Icon && <Icon size={17} className="input-icon" />}
        <input
          id={id}
          name={name}
          type={type}
          value={value}
          onChange={onChange}
          placeholder={placeholder}
          autoComplete={autoComplete}
          className={`field-input ${error ? 'has-error' : ''}`}
          style={!Icon ? { paddingLeft: '0.9rem' } : undefined}
          {...inputProps}
        />
      </div>
      {error && <span className="field-error">{error}</span>}
    </div>
  );
}
