package si.eracuni.eroute.dispatch;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "eroute.dispatch.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class DispatchScheduler {
  private final DispatchService dispatch;

  public DispatchScheduler(DispatchService dispatch) {
    this.dispatch = dispatch;
  }

  @Scheduled(fixedDelayString = "${eroute.dispatch.poll-interval:500ms}")
  public void dispatch() {
    dispatch.dispatchDue();
  }

  @Scheduled(fixedDelayString = "${eroute.dispatch.delivery-poll-interval:1s}")
  public void deliveries() {
    dispatch.pollDeliveries();
  }

  @Scheduled(fixedDelayString = "${eroute.dispatch.recovery-interval:60s}")
  public void recover() {
    dispatch.recoverStuck();
  }
}
