package pt.ua.kartylicious.payments;

import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a unit of work in a short database transaction. Provider network calls are always made
 * between calls to this runner, never inside the transaction.
 */
@Component
public class PaymentTransactionRunner {
  private final TransactionTemplate transactions;

  public PaymentTransactionRunner(TransactionTemplate transactions) {
    this.transactions = transactions;
  }

  public <T> T write(Supplier<T> work) {
    return transactions.execute(status -> work.get());
  }

  public void writeVoid(Runnable work) {
    transactions.executeWithoutResult(status -> work.run());
  }
}
