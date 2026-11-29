package si.eracuni.eroute.mock;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Pretend accounting program: records the webhook calls it receives so you can see (and test) the pushes. */
@RestController
@RequestMapping("/mock/accounting/webhook")
@ConditionalOnProperty(name = "eroute.mock.enabled", havingValue = "true")
public class MockWebhookReceiver {
  public record Received(Map<String, Object> event, String signature) {}

  private final List<Received> received = new CopyOnWriteArrayList<>();

  @PostMapping
  public void receive(@RequestBody Map<String, Object> event,
      @RequestHeader(value = "X-Eroute-Signature", required = false) String signature) {
    received.add(new Received(event, signature));
  }

  @GetMapping
  public List<Received> list() {
    return received;
  }
}
