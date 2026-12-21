import { useAuth } from '../auth/AuthContext.jsx'
import { navigate } from '../navigation.js'
import Brand from './Brand.jsx'
import HubDirectoryPage from './HubDirectoryPage.jsx'
import OperatorFleetManagement from './OperatorFleetManagement.jsx'
import OperatorMaintenance from './OperatorMaintenance.jsx'
import MunicipalBusinessKpis from './MunicipalBusinessKpis.jsx'
import MunicipalTechnicalMetrics from './MunicipalTechnicalMetrics.jsx'
import MunicipalRulesPage from './MunicipalRulesPage.jsx'

const ROLE_LABELS = {
  END_USER: 'End User',
  OPERATOR: 'Service Operator',
  MUNICIPAL_WORKER: 'Municipal Worker',
  ADMIN: 'Admin',
}

function DashboardPage({ username }) {
  const { logout, user } = useAuth()
  const isEndUser = user?.role === 'END_USER'
  const displayName = username || user?.username

  function handleLogout() {
    logout()
    navigate('/login')
  }

  return (
    <div className="app-shell">
      <header className="app-header">
        <div className="app-header__inner">
          <Brand />
          <div className="app-header__right">
            {user?.role && (
              <span className="role-badge">{ROLE_LABELS[user.role] || user.role}</span>
            )}
            <button className="btn btn--ghost btn--sm" type="button" onClick={handleLogout}>
              Logout
            </button>
          </div>
        </div>
      </header>

      <main className="app-main">
        {isEndUser ? (
          <>
            <section className="welcome" aria-labelledby="welcome-title">
              <div>
                <p className="eyebrow">ACCOUNT READY</p>
                <h1 id="welcome-title">
                  {displayName ? `Welcome, ${displayName}.` : 'Welcome to Kartylicious.'}
                </h1>
                <p className="welcome__copy">
                  Your next ride is waiting at a municipal hub. Pick a kart, check the battery,
                  and go.
                </p>
              </div>
              <div className="welcome__badge" aria-hidden="true">
                <span>25</span>
                <small>km/h max</small>
              </div>
            </section>
            <HubDirectoryPage />
          </>
        ) : (
          <>
            <section className="welcome welcome--staff" aria-labelledby="staff-dashboard-title">
              <div>
                <p className="eyebrow">STAFF WORKSPACE</p>
                <h1 id="staff-dashboard-title">
                  {staffRoleName(user?.role)} dashboard
                </h1>
                <p className="welcome__copy">
                  {user?.role === 'OPERATOR'
                    ? 'Monitor the fleet, manage hubs and mini-karts, and keep maintenance moving.'
                    : user?.role === 'ADMIN'
                      ? 'Manage staff accounts and role access for the Kartylicious platform.'
                      : 'Review municipal usage rules and monitor the service agreement.'}
                </p>
              </div>
              {user?.role === 'ADMIN' && (
                <a className="btn btn--primary" href="/admin/users">
                  User management
                </a>
              )}
            </section>

            {user?.role === 'OPERATOR' ? (
              <div className="staff-workspace">
                <OperatorFleetManagement />
                <OperatorMaintenance />
              </div>
            ) : user?.role === 'MUNICIPAL_WORKER' ? (
              <>
                <MunicipalBusinessKpis />
                <MunicipalTechnicalMetrics />
                <MunicipalRulesPage />
              </>
            ) : (
              !user?.role || user.role === 'ADMIN' ? null : (
                <section className="panel" aria-labelledby="municipal-panel-title">
                  <h2 id="municipal-panel-title">Municipal overview</h2>
                  <p className="muted">
                    This account does not use the end-user rental dashboard.
                  </p>
                </section>
              )
            )}
          </>
        )}
<<<<<<< HEAD

        <a className="dashboard-link" href="/">
          Back to Kartylicious <span aria-hidden="true">↗</span>
        </a>
        {isEndUser && (
          <a className="dashboard-link" href="/account/payment-method">
            Payment Settings
          </a>
        )}
        {user?.role === 'ADMIN' && (
          <a className="dashboard-link" href="/admin/users">
            User management
          </a>
        )}
        <button className="dashboard-link" type="button" onClick={handleLogout}>
          Logout
        </button>
=======
>>>>>>> 1c8ffd66682a9f4107259210a2fd85f082aa5a6d
      </main>

      <footer className="app-footer">
        <span>KARTYLICIOUS</span>
        <span>MADE TO MOVE YOU</span>
      </footer>
    </div>
  )
}

export default DashboardPage

function staffRoleName(role) {
  if (role === 'ADMIN') return 'Administration'
  if (role === 'OPERATOR') return 'Service operator'
  if (role === 'MUNICIPAL_WORKER') return 'Municipal worker'
  return 'Staff'
}
