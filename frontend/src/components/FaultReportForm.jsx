import { useState } from 'react'
import { submitFault } from '../api/faultsApi.js'

export default function FaultReportForm({ kartId, token, onCancel, onSubmitted }) {
  const [category, setCategory] = useState('NORMAL')
  const [description, setDescription] = useState('')
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  async function submit(event) {
    event.preventDefault()
    if (!description.trim()) {
      setError('Describe the issue')
      return
    }
    setSubmitting(true)
    setError('')
    try {
      const result = await submitFault({ kartId, category, description }, token)
      onSubmitted(result.message, category)
    } catch (submitError) {
      setError(submitError.message)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <form
      aria-label={`Report Fault for ${kartId}`}
      className="fault-form"
      noValidate
      onSubmit={submit}
    >
      <label>
        Category
        <select value={category} onChange={(event) => setCategory(event.target.value)}>
          <option value="NORMAL">Normal</option>
          <option value="CRITICAL">Critical</option>
        </select>
      </label>
      <label>
        Description
        <textarea
          value={description}
          onChange={(event) => setDescription(event.target.value)}
          aria-invalid={Boolean(error)}
          aria-required="true"
          rows={2}
        />
      </label>
      {error && (
        <p className="alert alert--error" role="alert">
          {error}
        </p>
      )}
      <div className="fault-form__actions">
        <button className="btn btn--primary btn--sm" disabled={submitting} type="submit">
          Submit
        </button>
        <button className="btn btn--ghost btn--sm" disabled={submitting} onClick={onCancel} type="button">
          Cancel
        </button>
      </div>
    </form>
  )
}
