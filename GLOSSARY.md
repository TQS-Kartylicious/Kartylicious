# Kartylicious

Kartylicious manages mini-kart rentals, including reservations, rides and payments.

## Language

**End User**:
The person who rents a mini-kart for a reserved or immediate ride.
_Avoid_: Account, customer

**Immediate Ride**:
A ride started without a prior reservation. It requires a new **Deposit Authorization** at ride start.
_Avoid_: Walk-up ride

**Reserved Ride**:
A ride started from a confirmed reservation using that reservation’s valid **Deposit Authorization**.
_Avoid_: Prepaid ride

**Payment Method**:
The debit or credit card an **End User** has saved for future rentals. An **End User** can have at most one saved card.
_Avoid_: Wallet, default card

**Expired Payment Method**:
A saved **Payment Method** whose expiration month has passed. It is no longer eligible for a new **Deposit Authorization**.
_Avoid_: Missing card, declined card

**Payment Method Validation**:
An assessment of whether a card is acceptable for future use. It does not guarantee **Deposit Authorization**.
_Avoid_: Deposit approval

**Security Deposit**:
An amount temporarily held to secure a rental.
_Avoid_: Fare, rental fee

**Deposit Authorization**:
Approval to hold a **Security Deposit** against a specific **Payment Method** for one rental. The authorization remains tied to the original card if the **End User** replaces or removes it.
_Avoid_: Card validation, payment capture
