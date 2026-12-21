import { useEffect, useRef, useState } from 'react'
import {
  getPaymentMethod,
  removePaymentMethod,
  replacePaymentMethod,
  savePaymentMethod,
} from '../api/paymentMethodsApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { navigate } from '../navigation.js'
import Brand from './Brand.jsx'

const INVALID_CARD_DETAILS = 'Invalid card details'

function digitsOnly(value, maxLength) {
  return String(value || '')
    .replace(/\D/g, '')
    .slice(0, maxLength)
}

function formatCardNumber(value) {
  const digits = digitsOnly(value, 19)
  return digits.replace(/(\d{4})(?=\d)/g, '$1 ')
}

function formatExpiry(value) {
  const text = String(value || '')
  const slashIndex = text.indexOf('/')
  if (slashIndex === 1) {
    const month = digitsOnly(text.slice(0, slashIndex), 2).padStart(2, '0')
    const year = digitsOnly(text.slice(slashIndex + 1), 2)
    return year ? `${month}/${year}` : `${month}/`
  }
  const digits = digitsOnly(text, 4)
  if (digits.length <= 2) return digits
  return `${digits.slice(0, 2)}/${digits.slice(2)}`
}

function parseExpiry(value) {
  const [rawMonth, rawYear] = String(value || '').split('/')
  const month = Number(rawMonth)
  const yearDigits = rawYear || ''
  let year = Number(yearDigits)
  if (yearDigits.length === 2 && Number.isFinite(year)) {
    year += 2000
  }
  return {
    expiryMonth: month,
    expiryYear: year,
    monthPresent: rawMonth !== '',
    yearPresent: yearDigits !== '',
  }
}

function passesLuhn(digits) {
  let sum = 0
  let doubleDigit = false
  for (let index = digits.length - 1; index >= 0; index -= 1) {
    let digit = digits.charCodeAt(index) - 48
    if (doubleDigit) {
      digit *= 2
      if (digit > 9) digit -= 9
    }
    sum += digit
    doubleDigit = !doubleDigit
  }
  return sum % 10 === 0
}

function isValidCard(number, expiry, cvc) {
  const digits = number.replaceAll(' ', '')
  if (!/^\d{13,19}$/.test(digits) || !passesLuhn(digits)) return false
  const { expiryMonth, expiryYear, monthPresent, yearPresent } = parseExpiry(expiry)
  if (!monthPresent || !yearPresent) return false
  if (!Number.isInteger(expiryMonth) || expiryMonth < 1 || expiryMonth > 12) return false
  if (!Number.isInteger(expiryYear) || expiryYear < 1000 || expiryYear > 9999) return false
  const now = new Date()
  const currentYear = now.getUTCFullYear()
  const currentMonth = now.getUTCMonth() + 1
  if (expiryYear < currentYear) return false
  if (expiryYear === currentYear && expiryMonth < currentMonth) return false
  return /^\d{3,4}$/.test(cvc)
}

function PaymentSettingsPage() {
  const { token, user, logout } = useAuth()
  const [method, setMethod] = useState(null)
  const [etag, setEtag] = useState(null)
  const [isEditing, setIsEditing] = useState(false)
  const [isConfirmingRemoval, setIsConfirmingRemoval] = useState(false)
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [number, setNumber] = useState('')
  const [expiry, setExpiry] = useState('')
  const [cvc, setCvc] = useState('')
  const [isSaving, setIsSaving] = useState(false)
  const [isRemoving, setIsRemoving] = useState(false)
  const savingRef = useRef(false)
  const removingRef = useRef(false)

  useEffect(() => {
    let isCancelled = false
    setIsLoading(true)
    setLoadError('')
    getPaymentMethod(token)
      .then((result) => {
        if (isCancelled) return
        setMethod(result.method)
        setEtag(result.etag)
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

  function clearInputs() {
    setNumber('')
    setExpiry('')
    setCvc('')
  }

  function handleEdit() {
    clearInputs()
    setError('')
    setMessage('')
    setIsEditing(true)
  }

  function handleCancel() {
    clearInputs()
    setError('')
    setMessage('')
    setIsEditing(false)
  }

  function handleRequestRemoval() {
    clearInputs()
    setError('')
    setMessage('')
    setIsConfirmingRemoval(true)
  }

  function handleCancelRemoval() {
    setError('')
    setMessage('')
    setIsConfirmingRemoval(false)
  }

  async function handleRemove() {
    if (removingRef.current || isRemoving) return
    removingRef.current = true
    setIsRemoving(true)
    setError('')
    setMessage('')
    try {
      await removePaymentMethod(etag, token)
      setMethod(null)
      setEtag(null)
      setIsEditing(false)
      setIsConfirmingRemoval(false)
      clearInputs()
      setMessage('Payment method removed.')
    } catch (removeError) {
      setError(removeError.message)
      setIsConfirmingRemoval(false)
    } finally {
      removingRef.current = false
      setIsRemoving(false)
    }
  }

  async function handleSubmit(event) {
    event.preventDefault()
    if (savingRef.current || isSaving) return
    setError('')
    setMessage('')
    const digits = number.replaceAll(' ', '')
    if (!isValidCard(number, expiry, cvc)) {
      setError(INVALID_CARD_DETAILS)
      return
    }
    const { expiryMonth, expiryYear } = parseExpiry(expiry)
    const isReplacement = Boolean(method)
    savingRef.current = true
    setIsSaving(true)
    try {
      const card = {
        number: digits,
        expiryMonth,
        expiryYear,
        cvc,
      }
      const result = isReplacement
        ? await replacePaymentMethod(card, etag, token)
        : await savePaymentMethod(card, token)
      setMethod(result.method)
      setEtag(result.etag)
      setMessage(isReplacement ? 'Payment method updated.' : 'Payment method saved.')
      clearInputs()
      if (isReplacement) setIsEditing(false)
    } catch (saveError) {
      setError(saveError.message)
    } finally {
      savingRef.current = false
      setIsSaving(false)
    }
  }

  function handleNumberChange(event) {
    setError('')
    setNumber(formatCardNumber(event.target.value))
  }

  function handleExpiryChange(event) {
    setError('')
    setExpiry(formatExpiry(event.target.value))
  }

  function handleCvcChange(event) {
    setError('')
    setCvc(digitsOnly(event.target.value, 4))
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
          ) : loadError ? null : (
            <>
              {method ? (
                <>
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
                  {!isEditing && !isConfirmingRemoval && (
                    <div className="form-actions">
                      <button
                        className="btn btn--primary"
                        type="button"
                        onClick={handleEdit}
                      >
                        Update payment method
                      </button>
                      <button
                        className="btn btn--ghost"
                        type="button"
                        onClick={handleRequestRemoval}
                      >
                        Remove payment method
                      </button>
                    </div>
                  )}
                  {!isEditing && isConfirmingRemoval && (
                    <section
                      className="payment-removal"
                      role="alertdialog"
                      aria-labelledby="remove-payment-title"
                      aria-describedby="remove-payment-warning"
                    >
                      <h2 id="remove-payment-title">Remove payment method?</h2>
                      <p id="remove-payment-warning">
                        You will need to add a payment method before making a new reservation or
                        starting an immediate ride.
                      </p>
                      <div className="form-actions">
                        <button
                          className="btn btn--ghost"
                          type="button"
                          onClick={handleCancelRemoval}
                          disabled={isRemoving}
                        >
                          Cancel
                        </button>
                        <button
                          className="btn btn--danger"
                          type="button"
                          onClick={handleRemove}
                          disabled={isRemoving}
                          aria-busy={isRemoving}
                        >
                          {isRemoving ? 'Removing…' : 'Remove'}
                        </button>
                      </div>
                    </section>
                  )}
                </>
              ) : (
                <p className="empty-state" role="status">
                  No payment method saved.
                </p>
              )}
              {(!method || isEditing) && (
                <form className="form-stack" onSubmit={handleSubmit} noValidate>
                  <div className="form-field">
                    <label htmlFor="card-number">Card number</label>
                    <input
                      id="card-number"
                      name="cardNumber"
                      type="text"
                      inputMode="numeric"
                      pattern="[0-9 ]*"
                      autoComplete="cc-number"
                      placeholder="4242 4242 4242 4242"
                      maxLength={23}
                      value={number}
                      onChange={handleNumberChange}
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
                        pattern="[0-9/]*"
                        autoComplete="cc-exp"
                        placeholder="MM/YY"
                        maxLength={5}
                        value={expiry}
                        onChange={handleExpiryChange}
                      />
                    </div>
                    <div className="form-field">
                      <label htmlFor="card-cvc">CVC</label>
                      <input
                        id="card-cvc"
                        name="cardCvc"
                        type="password"
                        inputMode="numeric"
                        pattern="[0-9]*"
                        autoComplete="cc-csc"
                        maxLength={4}
                        value={cvc}
                        onChange={handleCvcChange}
                      />
                    </div>
                  </div>
                  <div className="form-actions">
                    {method && (
                      <button
                        className="btn btn--ghost"
                        type="button"
                        onClick={handleCancel}
                        disabled={isSaving}
                      >
                        Cancel
                      </button>
                    )}
                    <button
                      className="btn btn--primary"
                      type="submit"
                      disabled={isSaving}
                      aria-busy={isSaving}
                    >
                      {isSaving
                        ? method
                          ? 'Updating…'
                          : 'Saving…'
                        : method
                          ? 'Update payment method'
                          : 'Save payment method'}
                    </button>
                  </div>
                </form>
              )}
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
