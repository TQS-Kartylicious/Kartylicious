import { useEffect, useState } from 'react'
import { getPaymentMethod, savePaymentMethod } from '../api/paymentMethodsApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import Brand from './Brand.jsx'

function PaymentSettingsPage() {
  const { token } = useAuth()
  const [paymentMethod, setPaymentMethod] = useState(null)
  const [cardNumber, setCardNumber] = useState('')
  const [expirationMonth, setExpirationMonth] = useState('')
  const [expirationYear, setExpirationYear] = useState('')
  const [cvv, setCvv] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [isLoading, setIsLoading] = useState(true)
  const [isSaving, setIsSaving] = useState(false)

  useEffect(() => {
    let active = true
    setIsLoading(true)
    setError('')
    getPaymentMethod(token)
      .then((method) => {
        if (active) setPaymentMethod(method)
      })
      .catch((loadError) => {
        if (active) setError(loadError.message)
      })
      .finally(() => {
        if (active) setIsLoading(false)
      })

    return () => {
      active = false
    }
  }, [token])

  async function submitPaymentMethod(event) {
    event.preventDefault()
    setIsSaving(true)
    setMessage('')
    setError('')
    try {
      const saved = await savePaymentMethod({
        cardNumber,
        expirationMonth: Number(expirationMonth),
        expirationYear: Number(expirationYear),
        cvv,
      }, token)
      setPaymentMethod(saved)
      setMessage(saved.message)
    } catch (saveError) {
      setError(saveError.message)
    } finally {
      setCardNumber('')
      setExpirationMonth('')
      setExpirationYear('')
      setCvv('')
      setIsSaving(false)
    }
  }

  return (
    <div className="page-shell dashboard-shell">
      <header className="site-header">
        <Brand />
        <span className="header-note">
          <span className="header-note__dot" aria-hidden="true" />
          Payment settings
        </span>
      </header>

      <main className="payment-settings">
        <div className="dashboard-welcome">
          <p className="eyebrow">YOUR ACCOUNT</p>
          <h1>Payment Settings</h1>
          <p className="dashboard-copy">Add or update the card associated with your account.</p>
        </div>

        <section className="payment-settings__card" aria-labelledby="payment-settings-title">
          <div className="payment-settings__heading">
            <p className="eyebrow">SIMULATED PAYMENT METHOD</p>
            <h2 id="payment-settings-title">
              {paymentMethod ? 'Update your card' : 'Add a card'}
            </h2>
          </div>

          {paymentMethod && (
            <p className="payment-settings__summary" role="status">
              Current method: {paymentMethod.brand} ending in {paymentMethod.lastFour},
              expires {String(paymentMethod.expirationMonth).padStart(2, '0')}/
              {paymentMethod.expirationYear}
            </p>
          )}

          {isLoading ? (
            <p className="payment-settings__status" role="status">Loading payment settings…</p>
          ) : (
            <form className="payment-settings__form" onSubmit={submitPaymentMethod}>
              <label className="payment-settings__field">
                Card number
                <input
                  autoComplete="off"
                  inputMode="numeric"
                  maxLength="25"
                  onChange={(event) => setCardNumber(event.target.value)}
                  required
                  value={cardNumber}
                />
              </label>
              <div className="payment-settings__row">
                <label className="payment-settings__field">
                  Expiration month
                  <input
                    autoComplete="off"
                    inputMode="numeric"
                    max="12"
                    min="1"
                    onChange={(event) => setExpirationMonth(event.target.value)}
                    required
                    type="number"
                    value={expirationMonth}
                  />
                </label>
                <label className="payment-settings__field">
                  Expiration year
                  <input
                    autoComplete="off"
                    inputMode="numeric"
                    max="9999"
                    min="1000"
                    onChange={(event) => setExpirationYear(event.target.value)}
                    required
                    type="number"
                    value={expirationYear}
                  />
                </label>
              </div>
              <label className="payment-settings__field">
                CVV
                <input
                  autoComplete="off"
                  inputMode="numeric"
                  maxLength="3"
                  minLength="3"
                  onChange={(event) => setCvv(event.target.value)}
                  pattern="[0-9]{3}"
                  required
                  type="password"
                  value={cvv}
                />
              </label>

              {message && <p className="payment-settings__message" role="status">{message}</p>}
              {error && <p className="payment-settings__error" role="alert">{error}</p>}

              <button className="booking-confirm" disabled={isSaving} type="submit">
                {isSaving ? 'Saving…' : paymentMethod ? 'Update payment method' : 'Save payment method'}
              </button>
            </form>
          )}

          <p className="payment-settings__disclosure">
            This simulator checks card format, checksum, and expiry only. It does
            not verify card ownership or whether the card can make payments.
          </p>
        </section>

        <a className="dashboard-link" href="/dashboard">
          Back to dashboard <span aria-hidden="true">↗</span>
        </a>
      </main>

      <footer className="site-footer">
        <span>KARTYLICIOUS</span>
        <span>MADE TO MOVE YOU</span>
      </footer>
    </div>
  )
}

export default PaymentSettingsPage
