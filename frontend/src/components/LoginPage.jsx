import { useState } from 'react'
import { useAuth } from '../auth/AuthContext.jsx'
import { navigate } from '../navigation.js'
import Brand, { KartIllustration } from './Brand.jsx'
import KartRideTransition from './KartRideTransition.jsx'

function LoginPage() {
  const { login } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [fieldErrors, setFieldErrors] = useState({})
  const [formError, setFormError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [destination, setDestination] = useState('')

  function validate() {
    const errors = {}
    if (!email.trim()) errors.email = 'The email is required'
    if (!password) errors.password = 'The password is required'
    return errors
  }

  async function submit(event) {
    event.preventDefault()
    setFormError('')
    const errors = validate()
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) return

    setIsSubmitting(true)
    try {
      const result = await login(email.trim(), password)
      if (!result.success) {
        setFormError(result.body?.message || 'Incorrect email or password.')
        return
      }
      const isAdmin = result.user?.role === 'ADMIN'
      setDestination(isAdmin ? '/admin/users' : '/dashboard')
    } catch {
      setFormError('We could not connect to Kartylicious. Please try again.')
    } finally {
      setIsSubmitting(false)
    }
  }

  const isBusy = isSubmitting || Boolean(destination)

  return (
    <>
      <div className="auth-shell">
      <aside className="auth-hero">
        <div className="auth-hero__top">
          <Brand tone="light" />
        </div>
        <div className="auth-hero__body">
          <p className="eyebrow eyebrow--light">WELCOME BACK</p>
          <h1>Hop in. Your city is waiting.</h1>
          <p className="auth-hero__copy">
            Book a comfortable electric mini-kart at a hub near you and make the everyday
            trip a little more delicious.
          </p>
          <ul className="auth-hero__points">
            <li>Hub-to-hub rentals across the city</li>
            <li>Live battery and availability</li>
            <li>Simple, transparent trip fares</li>
          </ul>
        </div>
        <KartIllustration />
      </aside>

      <main className="auth-panel">
        <section className="auth-card" aria-labelledby="login-title">
          <div className="auth-card__heading">
            <p className="eyebrow">YOUR ACCOUNT</p>
            <h2 id="login-title">Log in</h2>
            <p className="auth-card__intro">Use the email and password you registered with.</p>
          </div>

          <form className="form-stack" noValidate onSubmit={submit}>
            <div className="form-field">
              <label htmlFor="email">Email</label>
              <input
                id="email"
                name="email"
                type="email"
                autoComplete="email"
                value={email}
                onChange={(event) => {
                  setEmail(event.target.value)
                  setFieldErrors((current) => ({ ...current, email: undefined }))
                  setFormError('')
                }}
                aria-invalid={Boolean(fieldErrors.email)}
                aria-describedby={fieldErrors.email ? 'email-error' : undefined}
              />
              {fieldErrors.email && (
                <p className="field-error" id="email-error" role="alert">
                  {fieldErrors.email}
                </p>
              )}
            </div>

            <div className="form-field">
              <label htmlFor="password">Password</label>
              <input
                id="password"
                name="password"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(event) => {
                  setPassword(event.target.value)
                  setFieldErrors((current) => ({ ...current, password: undefined }))
                  setFormError('')
                }}
                aria-invalid={Boolean(fieldErrors.password)}
                aria-describedby={fieldErrors.password ? 'password-error' : undefined}
              />
              {fieldErrors.password && (
                <p className="field-error" id="password-error" role="alert">
                  {fieldErrors.password}
                </p>
              )}
            </div>

            {formError && (
              <p className="alert alert--error" role="alert">
                {formError}
              </p>
            )}

            <button className="btn btn--primary btn--full" disabled={isBusy} type="submit">
              {isBusy ? 'Logging in…' : 'Log in'}
            </button>

            <p className="auth-switch">
              New to Kartylicious? <a href="/register">Create an account</a>
            </p>
          </form>
        </section>
      </main>
    </div>
    {destination && (
      <KartRideTransition
        message={
          destination === '/admin/users'
            ? 'All aboard! Taking you to the admin console…'
            : 'All aboard! Taking you to your dashboard…'
        }
        onComplete={() => navigate(destination)}
      />
    )}
    </>
  )
}

export default LoginPage
