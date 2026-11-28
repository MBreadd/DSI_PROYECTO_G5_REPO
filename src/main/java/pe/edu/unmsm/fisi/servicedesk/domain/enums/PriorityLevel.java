package pe.edu.unmsm.fisi.servicedesk.domain.enums;

/** Prioridades ITIL con tiempos contractuales de respuesta/resolución y umbral de alerta. */
public enum PriorityLevel {
    P1_CRITICAL(2, 15, 0.75),
    P2_HIGH(4, 30, 0.75),
    P3_MEDIUM(8, 60, 0.80),
    P4_LOW(24, 120, 0.85);

    private final int resolutionHours;
    private final int responseMinutes;
    private final double alertThresholdRatio;

    PriorityLevel(int resolutionHours, int responseMinutes, double alertThresholdRatio) {
        this.resolutionHours = resolutionHours;
        this.responseMinutes = responseMinutes;
        this.alertThresholdRatio = alertThresholdRatio;
    }

    public int getResolutionHours() {
        return resolutionHours;
    }

    public int getResponseMinutes() {
        return responseMinutes;
    }

    public double getAlertThresholdRatio() {
        return alertThresholdRatio;
    }
}
