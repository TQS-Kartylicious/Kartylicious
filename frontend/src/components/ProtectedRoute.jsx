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

export function AdminRoute({ children }) {
  const { token, user, isSessionLoading } = useAuth()
  const isAllowed = Boolean(token) && !isSessionLoading && user?.role === 'ADMIN'

  useEffect(() => {
    if (isSessionLoading) return
    if (!token || !user) {
      replacePath('/login')
      return
    }
    if (user.role !== 'ADMIN') {
      replacePath('/dashboard')
    }
  }, [isSessionLoading, token, user])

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

export function EndUserRoute({ children }) {
  const { token, user, isSessionLoading } = useAuth()
  const isAllowed = Boolean(token) && !isSessionLoading && user?.role === 'END_USER'

  useEffect(() => {
    if (isSessionLoading) return
    if (!token || !user) {
      replacePath('/login')
      return
    }
    if (user.role !== 'END_USER') {
      replacePath('/dashboard')
    }
  }, [isSessionLoading, token, user])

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

export default ProtectedRoute
