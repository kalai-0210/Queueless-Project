import { useCallback, useEffect, useState } from 'react';
import {
  BarChart3,
  Calendar,
  CalendarRange,
  FilterX,
  Layers,
  Loader2,
  RefreshCw,
  Ticket,
  TrendingUp
} from 'lucide-react';
import AlertBanner from '../components/AlertBanner';
import { getAdminAnalyticsReports, getAdminServices } from '../api/appointmentApi';
import { extractErrorMessage } from '../api/httpClient';
import { formatDisplayDate, formatDisplayDateTime } from '../utils/formatters';

function getOffsetDateString(offsetDays) {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export default function AdminAnalyticsPage() {
  const [services, setServices] = useState([]);
  const [startDate, setStartDate] = useState(() => getOffsetDateString(-6));
  const [endDate, setEndDate] = useState(() => getOffsetDateString(7));
  const [serviceId, setServiceId] = useState('');

  const [report, setReport] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [lastSynced, setLastSynced] = useState(null);

  useEffect(() => {
    let active = true;
    getAdminServices()
      .then((data) => {
        if (active) setServices(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        // Optional service selector fallback; main analytics request surfaces API errors
      });
    return () => {
      active = false;
    };
  }, []);

  const loadReports = useCallback(async () => {
    if (startDate && endDate && startDate > endDate) {
      setError('Start date cannot be after end date.');
      setLoading(false);
      return;
    }

    setLoading(true);
    setError('');
    try {
      const data = await getAdminAnalyticsReports({
        startDate: startDate || undefined,
        endDate: endDate || undefined,
        serviceId: serviceId ? Number(serviceId) : undefined
      });
      setReport(data);
      setLastSynced(new Date().toISOString());
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [startDate, endDate, serviceId]);

  useEffect(() => {
    loadReports();
  }, [loadReports]);

  const applyPreset = (startOffset, endOffset) => {
    setStartDate(getOffsetDateString(startOffset));
    setEndDate(getOffsetDateString(endOffset));
  };

  const summary = report?.summary || {
    totalAppointments: 0,
    bookedAppointments: 0,
    confirmedAppointments: 0,
    completedAppointments: 0,
    cancelledAppointments: 0,
    totalTokens: 0
  };

  const tokenStats = report?.tokenStats || {
    waitingTokens: 0,
    calledTokens: 0,
    servingTokens: 0,
    completedTokens: 0,
    cancelledTokens: 0,
    totalTokens: 0
  };

  const serviceStats = report?.serviceStats || [];
  const dailyStats = report?.dailyStats || [];

  const maxDailyAppointments = Math.max(
    1,
    ...dailyStats.map((d) => Number(d.totalAppointments) || 0)
  );
  const maxServiceAppointments = Math.max(
    1,
    ...serviceStats.map((s) => Number(s.totalAppointments) || 0)
  );
  const totalTokensDenom = Math.max(1, Number(tokenStats.totalTokens) || 0);

  const tokenBreakdownRows = [
    {
      key: 'waiting',
      label: 'Waiting',
      count: tokenStats.waitingTokens,
      barColor: '#0284c7',
      chipClass: 'token-state-chip token-state-waiting'
    },
    {
      key: 'called',
      label: 'Called',
      count: tokenStats.calledTokens,
      barColor: '#d97706',
      chipClass: 'token-state-chip token-state-called'
    },
    {
      key: 'serving',
      label: 'Serving',
      count: tokenStats.servingTokens,
      barColor: '#0d9488',
      chipClass: 'token-state-chip token-state-serving'
    },
    {
      key: 'completed',
      label: 'Completed',
      count: tokenStats.completedTokens,
      barColor: '#16a34a',
      chipClass: 'token-state-chip token-state-completed'
    },
    {
      key: 'cancelled',
      label: 'Cancelled',
      count: tokenStats.cancelledTokens,
      barColor: '#dc2626',
      chipClass: 'token-state-chip token-state-cancelled'
    }
  ];

  const hasRecords =
    summary.totalAppointments > 0 || summary.totalTokens > 0;

  return (
    <main className="dashboard-container">
      <div className="page-header">
        <div>
          <h1>Analytics &amp; Queue Reports</h1>
          <p>
            Historical appointment outcomes, token status distributions, daily volume, and service-wise performance.
          </p>
        </div>

        <div className="queue-header-actions">
          <button
            type="button"
            className="btn btn-outline btn-sm"
            onClick={() => applyPreset(-6, 0)}
          >
            Last 7 Days
          </button>
          <button
            type="button"
            className="btn btn-outline btn-sm"
            onClick={() => applyPreset(-6, 7)}
          >
            14-Day Window
          </button>
          <button
            type="button"
            className="btn btn-outline btn-sm"
            onClick={() => applyPreset(-29, 0)}
          >
            Last 30 Days
          </button>
          <button
            type="button"
            className="btn btn-outline"
            onClick={loadReports}
            disabled={loading}
          >
            <RefreshCw size={16} />
            Refresh
          </button>
        </div>
      </div>

      {/* Filters */}
      <section className="card" style={{ marginBottom: '1.25rem' }}>
        <div className="analytics-filter-grid">
          <div className="field-group">
            <label htmlFor="analytics-start-date" className="field-label">
              Start Date
            </label>
            <input
              id="analytics-start-date"
              type="date"
              className="field-select"
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
            />
          </div>

          <div className="field-group">
            <label htmlFor="analytics-end-date" className="field-label">
              End Date
            </label>
            <input
              id="analytics-end-date"
              type="date"
              className="field-select"
              value={endDate}
              onChange={(e) => setEndDate(e.target.value)}
            />
          </div>

          <div className="field-group">
            <label htmlFor="analytics-service" className="field-label">
              Service (Optional)
            </label>
            <select
              id="analytics-service"
              className="field-select"
              value={serviceId}
              onChange={(e) => setServiceId(e.target.value)}
            >
              <option value="">All Services</option>
              {services.map((svc) => (
                <option key={svc.id} value={String(svc.id)}>
                  {svc.name} {!svc.isActive ? '(Inactive)' : ''}
                </option>
              ))}
            </select>
          </div>

          {serviceId && (
            <div style={{ display: 'flex', alignItems: 'flex-end' }}>
              <button
                type="button"
                className="btn btn-outline"
                onClick={() => setServiceId('')}
              >
                <FilterX size={15} />
                All Services
              </button>
            </div>
          )}
        </div>

        {lastSynced && !error && (
          <p className="queue-last-updated">
            Report range:{' '}
            <strong>
              {formatDisplayDate(report?.startDate || startDate)} –{' '}
              {formatDisplayDate(report?.endDate || endDate)}
            </strong>
            {report?.serviceName ? ` · Service: ${report.serviceName}` : ' · All Services'} · Last refreshed:{' '}
            {formatDisplayDateTime(lastSynced)}
          </p>
        )}
      </section>

      {error && (
        <div style={{ marginBottom: '1rem' }}>
          <AlertBanner type="error" message={error} />
          <button type="button" className="btn btn-outline" onClick={loadReports}>
            <RefreshCw size={16} />
            Retry
          </button>
        </div>
      )}

      {loading ? (
        <div className="center-state">
          <Loader2 size={30} color="var(--teal-600)" className="spin" />
          <span>Generating analytics report...</span>
        </div>
      ) : !error && !hasRecords ? (
        <section className="card empty-state">
          <CalendarRange size={36} color="var(--teal-600)" />
          <h2>No appointment or queue data in this range</h2>
          <p>
            No appointments or generated tokens were found between{' '}
            <strong>{formatDisplayDate(startDate)}</strong> and{' '}
            <strong>{formatDisplayDate(endDate)}</strong>
            {serviceId ? ' for the selected service' : ''}. Adjust your date range or select All Services.
          </p>
        </section>
      ) : (
        !error && (
          <>
            {/* Appointment & Token Summary KPI Cards */}
            <section className="analytics-kpi-grid" aria-label="Appointment and token summary KPIs">
              <article className="card admin-kpi-card analytics-kpi-primary">
                <span className="admin-kpi-label">Total Appointments</span>
                <span className="admin-kpi-value">{summary.totalAppointments}</span>
              </article>
              <article className="card admin-kpi-card admin-kpi-waiting">
                <span className="admin-kpi-label">Booked</span>
                <span className="admin-kpi-value">{summary.bookedAppointments}</span>
              </article>
              <article className="card admin-kpi-card admin-kpi-called">
                <span className="admin-kpi-label">Confirmed</span>
                <span className="admin-kpi-value">{summary.confirmedAppointments}</span>
              </article>
              <article className="card admin-kpi-card admin-kpi-completed">
                <span className="admin-kpi-label">Completed</span>
                <span className="admin-kpi-value">{summary.completedAppointments}</span>
              </article>
              <article className="card admin-kpi-card admin-kpi-cancelled">
                <span className="admin-kpi-label">Cancelled</span>
                <span className="admin-kpi-value">{summary.cancelledAppointments}</span>
              </article>
              <article className="card admin-kpi-card admin-kpi-serving">
                <span className="admin-kpi-label">Generated Tokens</span>
                <span className="admin-kpi-value">{summary.totalTokens}</span>
              </article>
            </section>

            {/* Token Status Breakdown + Daily Appointments Bar Chart */}
            <section className="analytics-two-col" style={{ marginBottom: '1.25rem' }}>
              <article className="card">
                <div className="queue-section-header">
                  <h2 className="card-title" style={{ marginBottom: 0 }}>
                    <Ticket size={18} />
                    Token Status Breakdown ({tokenStats.totalTokens})
                  </h2>
                </div>

                {tokenStats.totalTokens === 0 ? (
                  <p className="queue-section-empty">
                    No queue tokens recorded in this date range.
                  </p>
                ) : (
                  <div className="analytics-hbar-list">
                    {tokenBreakdownRows.map((row) => {
                      const pct = Math.round((Number(row.count) / totalTokensDenom) * 100);
                      return (
                        <div key={row.key} className="analytics-hbar-item">
                          <div className="analytics-hbar-head">
                            <span className={row.chipClass}>{row.label}</span>
                            <span className="analytics-hbar-val">
                              <strong>{row.count}</strong> ({pct}%)
                            </span>
                          </div>
                          <div className="analytics-hbar-track">
                            <div
                              className="analytics-hbar-fill"
                              style={{
                                width: `${row.count > 0 ? Math.max(4, pct) : 0}%`,
                                backgroundColor: row.barColor
                              }}
                            />
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </article>

              <article className="card">
                <div className="queue-section-header">
                  <h2 className="card-title" style={{ marginBottom: 0 }}>
                    <BarChart3 size={18} />
                    Daily Appointment Volume
                  </h2>
                </div>

                {dailyStats.length === 0 ? (
                  <p className="queue-section-empty">
                    No daily appointment activity found in this range.
                  </p>
                ) : (
                  <div className="analytics-vbar-scroll">
                    <div className="analytics-vbar-chart" role="img" aria-label="Daily appointment bar chart">
                      {dailyStats.map((day) => {
                        const totalHeightPct = Math.round(
                          ((Number(day.totalAppointments) || 0) / maxDailyAppointments) * 100
                        );
                        return (
                          <div key={day.date} className="analytics-vbar-col">
                            <span className="analytics-vbar-count">{day.totalAppointments}</span>
                            <div className="analytics-vbar-track">
                              <div
                                className="analytics-vbar-fill"
                                style={{
                                  height: `${day.totalAppointments > 0 ? Math.max(8, totalHeightPct) : 0}%`
                                }}
                                title={`${formatDisplayDate(day.date)}: ${day.totalAppointments} appointments (${day.completedAppointments} completed, ${day.cancelledAppointments} cancelled)`}
                              />
                            </div>
                            <span className="analytics-vbar-label">
                              {day.date ? day.date.slice(5) : ''}
                            </span>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                )}
              </article>
            </section>

            {/* Service-Wise Performance Chart + Table */}
            <section className="card" style={{ marginBottom: '1.25rem' }}>
              <div className="queue-section-header">
                <h2 className="card-title" style={{ marginBottom: 0 }}>
                  <Layers size={18} />
                  Service-Wise Performance ({serviceStats.length})
                </h2>
              </div>

              {serviceStats.length === 0 ? (
                <p className="queue-section-empty">No services match the current filter.</p>
              ) : (
                <>
                  <div className="analytics-hbar-list" style={{ marginBottom: '1.25rem' }}>
                    {serviceStats.map((svc) => {
                      const totalPct = Math.round(
                        ((Number(svc.totalAppointments) || 0) / maxServiceAppointments) * 100
                      );
                      const completedPct =
                        svc.totalAppointments > 0
                          ? Math.round((svc.completedAppointments / svc.totalAppointments) * 100)
                          : 0;
                      return (
                        <div key={svc.serviceId} className="analytics-hbar-item">
                          <div className="analytics-hbar-head">
                            <span>
                              <strong>{svc.serviceName}</strong>{' '}
                              {!svc.isActive && (
                                <span className="status-pill status-inactive" style={{ marginLeft: 6 }}>
                                  Inactive
                                </span>
                              )}
                            </span>
                            <span className="analytics-hbar-val">
                              <strong>{svc.totalAppointments}</strong> appts ·{' '}
                              {svc.completedAppointments} completed ({completedPct}%) ·{' '}
                              {svc.totalTokens} tokens
                            </span>
                          </div>
                          <div className="analytics-hbar-track">
                            <div
                              className="analytics-hbar-fill"
                              style={{
                                width: `${svc.totalAppointments > 0 ? Math.max(4, totalPct) : 0}%`,
                                backgroundColor: 'var(--teal-700)'
                              }}
                            />
                          </div>
                        </div>
                      );
                    })}
                  </div>

                  <div style={{ overflowX: 'auto' }}>
                    <table className="users-table">
                      <thead>
                        <tr>
                          <th>Service Name</th>
                          <th>Total Appointments</th>
                          <th>Completed</th>
                          <th>Cancelled</th>
                          <th>Total Tokens</th>
                        </tr>
                      </thead>
                      <tbody>
                        {serviceStats.map((svc) => (
                          <tr key={svc.serviceId}>
                            <td>
                              <strong>{svc.serviceName}</strong>
                            </td>
                            <td>{svc.totalAppointments}</td>
                            <td>{svc.completedAppointments}</td>
                            <td>{svc.cancelledAppointments}</td>
                            <td>{svc.totalTokens}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </>
              )}
            </section>

            {/* Daily Appointment Statistics Table */}
            <section className="card">
              <div className="queue-section-header">
                <h2 className="card-title" style={{ marginBottom: 0 }}>
                  <TrendingUp size={18} />
                  Daily Appointment Statistics ({dailyStats.length} days with activity)
                </h2>
              </div>

              {dailyStats.length === 0 ? (
                <p className="queue-section-empty">No daily records in this date range.</p>
              ) : (
                <div style={{ overflowX: 'auto' }}>
                  <table className="users-table">
                    <thead>
                      <tr>
                        <th>Date</th>
                        <th>Total Appointments</th>
                        <th>Booked</th>
                        <th>Confirmed</th>
                        <th>Completed</th>
                        <th>Cancelled</th>
                        <th>Total Tokens</th>
                      </tr>
                    </thead>
                    <tbody>
                      {dailyStats.map((day) => (
                        <tr key={day.date}>
                          <td>
                            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                              <Calendar size={13} color="var(--text-muted)" />
                              <strong>{formatDisplayDate(day.date)}</strong>
                            </span>
                          </td>
                          <td>{day.totalAppointments}</td>
                          <td>{day.bookedAppointments}</td>
                          <td>{day.confirmedAppointments}</td>
                          <td>{day.completedAppointments}</td>
                          <td>{day.cancelledAppointments}</td>
                          <td>{day.totalTokens}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          </>
        )
      )}
    </main>
  );
}
