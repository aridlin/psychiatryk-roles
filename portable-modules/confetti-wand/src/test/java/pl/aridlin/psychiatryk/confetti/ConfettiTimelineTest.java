package pl.aridlin.psychiatryk.confetti;
import java.util.UUID;
public final class ConfettiTimelineTest {
 public static void main(String[] args){
  var t=new ConfettiTimeline();var a=UUID.randomUUID();var b=UUID.randomUUID();
  assert t.arm(a,100);assert !t.arm(a,110):"Repeated hits must not extend the countdown";
  assert t.due(129).isEmpty():"No early detonation";
  assert t.due(130).equals(java.util.List.of(a)):"Burst at exactly 30 ticks";
  assert t.due(131).isEmpty():"Burst exactly once";
  assert t.arm(a,140);t.cancel(a);assert t.due(180).isEmpty():"Disconnect cancels pending burst";
  assert t.arm(a,200);assert t.arm(b,205);assert t.due(230).equals(java.util.List.of(a));assert t.due(235).equals(java.util.List.of(b)):"Independent patients";
  t.arm(a,240);t.clear();assert t.due(500).isEmpty():"Server stop clears pending targets";
  assert t.arm(a,0);assert t.due(30).contains(a):"New server tick epoch works";
  System.out.println("PASS: deadline, duplicate-hit, one-shot, cancellation, concurrent-target and restart checks");
 }
}
