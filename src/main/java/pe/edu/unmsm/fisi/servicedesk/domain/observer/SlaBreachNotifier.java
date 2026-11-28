package pe.edu.unmsm.fisi.servicedesk.domain.observer;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Sujeto observable seguro ante concurrencia que despacha alertas SLA aislando fallos por observador. */
public class SlaBreachNotifier implements ISlaSubject {

    private static final Logger LOGGER = Logger.getLogger(SlaBreachNotifier.class.getName());

    private final List<ISlaObserver> observers = new CopyOnWriteArrayList<>();

    @Override
    public void attach(ISlaObserver observer) {
        Objects.requireNonNull(observer, "observer requerido");
        if (!observers.contains(observer)) {
            observers.add(observer);
        }
    }

    @Override
    public void detach(ISlaObserver observer) {
        if (observer != null) {
            observers.remove(observer);
        }
    }

    @Override
    public void notifyObservers(SlaBreachEvent event) {
        Objects.requireNonNull(event, "event requerido");
        for (ISlaObserver observer : observers) {
            try {
                observer.onSlaBreached(event);
            } catch (Exception ex) {
                LOGGER.log(
                        Level.WARNING,
                        "Fallo aislado al notificar observador SLA: " + observer.getClass().getSimpleName(),
                        ex
                );
            }
        }
    }
}
