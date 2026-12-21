import { useEffect, useState } from 'react'
import { getDepositQuote } from '../api/ridesApi.js'

const euroFormat = new Intl.NumberFormat(undefined, {
  style: 'currency',
  currency: 'EUR',
})

function DepositAmountField({
  amount,
  onChange,
  onQuoteReady,
  token,
  id = 'deposit-amount',
}) {
  const [quote, setQuote] = useState(null)
  const [isLoading, setIsLoading] = useState(false)
  const [error, setError] = useState('')
  const numericAmount = Number(amount)
  const isValid = Number.isFinite(numericAmount) && numericAmount >= 5

  useEffect(() => {
    onQuoteReady?.(isValid && Boolean(quote) && !isLoading && !error)
  }, [error, isLoading, isValid, onQuoteReady, quote])

  useEffect(() => {
    let active = true
    if (!isValid) {
      setQuote(null)
      setError(amount ? 'The minimum deposit is €5.00.' : '')
      setIsLoading(false)
      return () => {
        active = false
      }
    }

    setIsLoading(true)
    setError('')
    const timer = window.setTimeout(() => {
      getDepositQuote(numericAmount.toFixed(2), token)
        .then((result) => {
          if (active) setQuote(result)
        })
        .catch((failure) => {
          if (active) {
            setQuote(null)
            setError(failure.message)
          }
        })
        .finally(() => {
          if (active) setIsLoading(false)
        })
    }, 250)

    return () => {
      active = false
      window.clearTimeout(timer)
    }
  }, [amount, isValid, numericAmount, token])

  return (
    <div className="deposit-amount">
      <label className="form-field" htmlFor={id}>
        <span>Ride deposit</span>
        <span className="deposit-amount__input">
          <span aria-hidden="true">€</span>
          <input
            aria-describedby={`${id}-estimate`}
            aria-invalid={!isValid}
            id={id}
            inputMode="decimal"
            min="5.00"
            onChange={(event) => onChange(event.target.value)}
            step="0.01"
            type="number"
            value={amount}
          />
        </span>
      </label>
      <div className="deposit-amount__estimate" id={`${id}-estimate`} aria-live="polite">
        {isLoading ? (
          <span className="field-hint">Updating your ride-time estimate…</span>
        ) : quote ? (
          <>
            <strong>About {quote.estimatedMinutes} minutes</strong>
            <span>
              estimated at current rates for {euroFormat.format(quote.depositAmount)}.
              Any fare above this deposit is charged separately.
            </span>
          </>
        ) : error ? (
          <span className={isValid ? 'field-error' : 'field-hint'}>{error}</span>
        ) : (
          <span className="field-hint">Enter at least €5.00 to see your estimated ride time.</span>
        )}
      </div>
    </div>
  )
}

export default DepositAmountField
