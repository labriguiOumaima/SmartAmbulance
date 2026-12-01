package ma.pfa.ambulance.simulation;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/** Un seul essai à la fois, quel que soit le scénario demandé. */
@Component
public class SimulationCoordinator {
    private final AtomicBoolean running = new AtomicBoolean();
    public boolean acquire() { return running.compareAndSet(false, true); }
    public void release() { running.set(false); }
}
