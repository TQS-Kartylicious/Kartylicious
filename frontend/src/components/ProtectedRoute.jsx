import { useEffect } from 'react'
import { useAuth } from '../auth/AuthContext.jsx'
import { replacePath } from '../navigation.js'

function ProtectedRoute({ children }) {
  const { token, user, isSessionLoading } = useAuth()
  const isAllowed = Boolean(token) && !isSessionLoading && Boolean(user)

  useEffect(() => {
    if (!isSessionLoading && (!token || !user)) {
      replacePath('/login')
    }
  }, [isSessionLoading, token, user])

  if (!token) return null
  if (isSessionLoading) {
    return (
      <div className="screen-loader" role="status">
        <span className="spinner" aria-hidden="true" />
        Loading your dashboard…
      </div>
    )
  }
  if (!user) return null
  return children
}

function RoleRoute({ role, children }) {
  const { token, user, isSessionLoading } = useAuth()
  const isAllowed = Boolean(token) && !isSessionLoading && user?.role === role

  useEffect(() => {
    if (isSessionLoading) return
    if (!token || !user) {
      replacePath('/login')
      return
    }
    if (user.role !== role) {
      replacePath('/dashboard')
    }
  }, [isSessionLoading, token, user, role])

  if (!isAllowed) {
    return (
      <div className="screen-loader" role="status">
        <span className="spinner" aria-hidden="true" />
        Checking access…
      </div>
    )
  }
  return children
}

export function AdminRoute({ children }) {
  return <RoleRoute role="ADMIN">{children}</RoleRoute>
}

export function EndUserRoute({ children }) {
  return <RoleRoute role="END_USER">{children}</RoleRoute>
}

export default ProtectedRoute
