export function formatCharge(amount) {
  return `€${Number(amount).toFixed(2)}`
}

export default function FareBreakdown({ fare }) {
  return (
    <dl className="ride-receipt__items">
      <dt>Base fare</dt>
      <dd>{formatCharge(fare.baseFare)}</dd>
      <dt>Time charge</dt>
      <dd>{formatCharge(fare.durationCharge)}</dd>
      <dt>Overtime fee</dt>
      <dd>{formatCharge(fare.overtimeFee)}</dd>
    </dl>
  )
}
