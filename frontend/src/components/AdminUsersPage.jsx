import { useEffect, useState } from 'react'
import {
  changeUserRole,
  createStaffAccount,
  deactivateUser,
  listUsers,
} from '../api/adminApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import Brand from './Brand.jsx'

const ROLE_OPTIONS = [
  ['OPERATOR', 'Service Operator'],
  ['MUNICIPAL_WORKER', 'Municipal Worker'],
  ['ADMIN', 'Admin'],
]

const ROLE_LABELS = {
  END_USER: 'End User',
  OPERATOR: 'Service Operator',
  MUNICIPAL_WORKER: 'Municipal Worker',
  ADMIN: 'Admin',
}

function readBody(response) {
  return response.json().catch(() => null)
}

function AdminUsersPage() {
  const { token } = useAuth()
  const [users, setUsers] = useState([])
  const [values, setValues] = useState({
    username: '',
    email: '',
    password: '',
    role: 'OPERATOR',
  })
  const [fieldErrors, setFieldErrors] = useState({})
  const [statusMessage, setStatusMessage] = useState('')
  const [errorMessage, setErrorMessage] = useState('')
  const [rowRoles, setRowRoles] = useState({})

  async function reloadUsers() {
    const response = await listUsers(token)
    const body = await readBody(response)
    if (!response.ok) {
      setErrorMessage(body?.message || 'Could not load users.')
      return
    }
    setUsers(body || [])
  }

  useEffect(() => {
    reloadUsers()
  }, [])

  function updateValue(event) {
    const { name, value } = event.target
    setValues((current) => ({ ...current, [name]: value }))
    setFieldErrors((current) => ({ ...current, [name]: undefined }))
  }

  async function createAccount(event) {
    event.preventDefault()
    setStatusMessage('')
    setErrorMessage('')
    setFieldErrors({})

    const response = await createStaffAccount(token, values)
    const body = await readBody(response)
    if (!response.ok) {
      if (body && typeof body === 'object' && !body.message) {
        setFieldErrors(body)
      } else {
        setErrorMessage(body?.message || 'Could not create the account.')
      }
      return
    }
    setStatusMessage(body.message)
    setValues({ username: '', email: '', password: '', role: 'OPERATOR' })
    await reloadUsers()
  }

  async function saveRole(id) {
    setStatusMessage('')
    setErrorMessage('')
    const response = await changeUserRole(token, id, rowRoles[id])
    const body = await readBody(response)
    if (!response.ok) {
      setErrorMessage(body?.message || 'Could not update the role.')
      return
    }
    setStatusMessage(body.message)
    await reloadUsers()
  }

  async function deactivate(id) {
    setStatusMessage('')
    setErrorMessage('')
    const response = await deactivateUser(token, id)
    const body = await readBody(response)
    if (!response.ok) {
      setErrorMessage(body?.message || 'Could not deactivate the account.')
      return
    }
    setStatusMessage(body.message)
    await reloadUsers()
  }

  return (
    <div className="app-shell">
      <header className="app-header">
        <div className="app-header__inner">
          <Brand />
          <div className="app-header__right">
            <span className="role-badge">Admin</span>
            <a className="btn btn--ghost btn--sm" href="/dashboard">
              Back to dashboard
            </a>
          </div>
        </div>
      </header>

      <main className="app-main">
        <section className="welcome welcome--staff" aria-labelledby="admin-title">
          <div>
            <p className="eyebrow">ADMIN / STAFF</p>
            <h1 id="admin-title">User management</h1>
            <p className="welcome__copy">
              Create staff accounts and manage roles and access across Kartylicious.
            </p>
          </div>
        </section>

        {statusMessage && (
          <p className="alert alert--success" role="status">
            {statusMessage}
          </p>
        )}
        {errorMessage && (
          <p className="alert alert--error" role="alert">
            {errorMessage}
          </p>
        )}

        <div className="admin-grid">
          <section className="panel" aria-labelledby="create-title">
            <div className="panel__head">
              <div>
                <p className="eyebrow">NEW ACCOUNT</p>
                <h2 id="create-title">Create staff account</h2>
              </div>
            </div>
            <form className="form-stack" noValidate onSubmit={createAccount}>
              {['username', 'email', 'password'].map((name) => (
                <div className="form-field" key={name}>
                  <label htmlFor={name}>{name[0].toUpperCase() + name.slice(1)}</label>
                  <input
                    id={name}
                    name={name}
                    type={name === 'password' ? 'password' : name === 'email' ? 'email' : 'text'}
                    value={values[name]}
                    onChange={updateValue}
                    aria-invalid={Boolean(fieldErrors[name])}
                    aria-describedby={fieldErrors[name] ? `${name}-error` : undefined}
                  />
                  {fieldErrors[name] && (
                    <p className="field-error" id={`${name}-error`} role="alert">
                      {fieldErrors[name]}
                    </p>
                  )}
                </div>
              ))}
              <div className="form-field">
                <label htmlFor="role">Role</label>
                <select id="role" name="role" value={values.role} onChange={updateValue}>
                  {ROLE_OPTIONS.map(([value, label]) => (
                    <option key={value} value={value}>
                      {label}
                    </option>
                  ))}
                </select>
              </div>
              <button className="btn btn--primary" type="submit">
                Create account
              </button>
            </form>
          </section>

          <section className="panel admin-users" aria-labelledby="users-title">
            <div className="panel__head">
              <div>
                <p className="eyebrow">ACCOUNTS</p>
                <h2 id="users-title">Users</h2>
              </div>
              <span className="count-chip">
                {users.length} {users.length === 1 ? 'user' : 'users'}
              </span>
            </div>
            {users.length === 0 ? (
              <p className="muted">No users yet.</p>
            ) : (
              <ul className="user-list">
                {users.map((user) => (
                  <li className="form-field user-row" key={user.id}>
                    <div className="user-row__identity">
                      <strong>{user.username}</strong>
                      <span className="user-row__email">{user.email}</span>
                      <span
                        className={`status-pill status-pill--${user.active ? 'available' : 'inactive'}`}
                      >
                        {user.active ? 'Active' : 'Inactive'}
                      </span>
                    </div>
                    <div className="user-row__controls">
                      <span className="user-row__role">
                        {ROLE_LABELS[user.role] || user.role}
                      </span>
                      <select
                        aria-label={`Access level for ${user.email}`}
                        value={rowRoles[user.id] || user.role}
                        onChange={(event) =>
                          setRowRoles((current) => ({
                            ...current,
                            [user.id]: event.target.value,
                          }))
                        }
                      >
                        <option value="END_USER">End User</option>
                        {ROLE_OPTIONS.map(([value, label]) => (
                          <option key={value} value={value}>
                            {label}
                          </option>
                        ))}
                      </select>
                      <button
                        className="btn btn--primary btn--sm"
                        type="button"
                        onClick={() => saveRole(user.id)}
                      >
                        Save role
                      </button>
                      {user.active && (
                        <button
                          className="btn btn--ghost btn--sm"
                          type="button"
                          onClick={() => deactivate(user.id)}
                        >
                          Deactivate
                        </button>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </div>
      </main>

      <footer className="app-footer">
        <span>KARTYLICIOUS</span>
        <span>MADE TO MOVE YOU</span>
      </footer>
    </div>
  )
}

export default AdminUsersPage
