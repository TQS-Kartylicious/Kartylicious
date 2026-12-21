import { useEffect, useState } from 'react'
import { getPaymentMethod, savePaymentMethod } from '../api/paymentMethodsApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { navigate } from '../navigation.js'
import Brand from './Brand.jsx'

function parseExpiry(value) {
  const [rawMonth, rawYear] = String(value || '').split('/')
  const month = Number(rawMonth)
  let year = Number(rawYear)
  if (Number.isFinite(year) && String(rawYear).trim().length === 2) {
    year += 2000
  }
  return { expiryMonth: month, expiryYear: year }
}

function PaymentSettingsPage() {
  const { token, user, logout } = useAuth()
  const [method, setMethod] = useState(null)
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [number, setNumber] = useState('')
  const [expiry, setExpiry] = useState('')
  const [cvc, setCvc] = useState('')
  const [isSaving, setIsSaving] = useState(false)

  useEffect(() => {
    let isCancelled = false
    setIsLoading(true)
    setLoadError('')
    getPaymentMethod(token)
      .then((result) => {
        if (!isCancelled) setMethod(result)
      })
      .catch((loadError) => {
        if (!isCancelled) setLoadError(loadError.message)
      })
      .finally(() => {
        if (!isCancelled) setIsLoading(false)
      })
    return () => {
      isCancelled = true
    }
  }, [token])

  function handleLogout() {
    logout()
    navigate('/login')
  }

  async function handleSubmit(event) {
    event.preventDefault()
    if (isSaving) return
    setIsSaving(true)
    setError('')
    setMessage('')
    const { expiryMonth, expiryYear } = parseExpiry(expiry)
    try {
      const saved = await savePaymentMethod(
        {
          number: number.replaceAll(' ', ''),
          expiryMonth,
          expiryYear,
          cvc,
        },
        token,
      )
      setMethod(saved)
      setMessage('Payment method saved.')
      setNumber('')
      setExpiry('')
      setCvc('')
    } catch (saveError) {
      setError(saveError.message)
    } finally {
      setIsSaving(false)
    }
  }

  return (
    <div className="app-shell">
      <header className="app-header">
        <div className="app-header__inner">
          <Brand />
          <div className="app-header__right">
            {user?.role && <span className="role-badge">End User</span>}
            <button className="btn btn--ghost btn--sm" type="button" onClick={handleLogout}>
              Logout
            </button>
          </div>
        </div>
      </header>

      <main className="app-main">
        <section className="panel payment-settings" aria-labelledby="payment-settings-title">
          <div className="section-head">
            <div>
              <p className="eyebrow">PAYMENT</p>
              <h1 id="payment-settings-title">Payment Settings</h1>
            </div>
            <button
              className="btn btn--ghost btn--sm"
              type="button"
              onClick={() => navigate('/dashboard')}
            >
              Back to dashboard
            </button>
          </div>

          <p className="sandbox-notice" role="note">
            <strong>Test environment</strong>
            <span>Payments are simulated. Use test card details only.</span>
          </p>

          {message && (
            <p className="alert alert--success" role="status">
              {message}
            </p>
          )}
          {(loadError || error) && (
            <p className="alert alert--error" role="alert">
              {loadError || error}
            </p>
          )}

          {isLoading ? (
            <p className="screen-loader" role="status">
              Loading your payment method…
            </p>
          ) : loadError ? null : method ? (
            <section className="payment-card" aria-labelledby="saved-payment-title">
              <h2 id="saved-payment-title">Saved payment method</h2>
              <p className="payment-card__brand">
                {method.brand} •••• {method.lastFourDigits}
              </p>
              <p className="payment-card__expiry">
                Expires {String(method.expiryMonth).padStart(2, '0')}/{method.expiryYear}
              </p>
              {method.expired && (
                <span className="status-pill status-pill--critical">Expired</span>
              )}
            </section>
          ) : (
            <>
              <p className="empty-state" role="status">
                No payment method saved.
              </p>
              <form className="form-stack" onSubmit={handleSubmit} noValidate>
                <div className="form-field">
                  <label htmlFor="card-number">Card number</label>
                  <input
                    id="card-number"
                    name="cardNumber"
                    type="text"
                    inputMode="numeric"
                    autoComplete="cc-number"
                    placeholder="4242 4242 4242 4242"
                    value={number}
                    onChange={(event) => setNumber(event.target.value)}
                  />
                </div>
                <div className="form-grid__row">
                  <div className="form-field">
                    <label htmlFor="card-expiry">Expiry date</label>
                    <input
                      id="card-expiry"
                      name="cardExpiry"
                      type="text"
                      inputMode="numeric"
                      autoComplete="cc-exp"
                      placeholder="MM/YY"
                      value={expiry}
                      onChange={(event) => setExpiry(event.target.value)}
                    />
                  </div>
                  <div className="form-field">
                    <label htmlFor="card-cvc">CVC</label>
                    <input
                      id="card-cvc"
                      name="cardCvc"
                      type="password"
                      inputMode="numeric"
                      autoComplete="cc-csc"
                      maxLength={4}
                      value={cvc}
                      onChange={(event) => setCvc(event.target.value)}
                    />
                  </div>
                </div>
                <div className="form-actions">
                  <button className="btn btn--primary" type="submit" disabled={isSaving}>
                    {isSaving ? 'Saving…' : 'Save payment method'}
                  </button>
                </div>
              </form>
            </>
          )}
        </section>
      </main>

      <footer className="app-footer">
        <span>KARTYLICIOUS</span>
        <span>MADE TO MOVE YOU</span>
      </footer>
    </div>
  )
}

export default PaymentSettingsPage
