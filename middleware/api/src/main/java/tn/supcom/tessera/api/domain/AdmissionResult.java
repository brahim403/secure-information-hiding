package tn.supcom.tessera.api.domain;

/**
 * Result of a scan decision taken by the server. Each result carries an alert
 * level (how urgent it is for the gate agent and the audit log) and a message
 * telling the agent what to do. Only {@link #ADMITTED} lets the holder in; every
 * refusal except {@link #ALREADY_USED} leaves the ticket unused.
 */
public enum AdmissionResult {

    ADMITTED(Alert.NONE,
            "Admitted: let the holder in."),
    WRONG_GATE(Alert.NOTICE,
            "Wrong gate: this ticket is for another gate at this event. "
                    + "Send the holder to the gate printed on the ticket. The ticket was not used."),
    WRONG_EVENT(Alert.WARNING,
            "Wrong event: this ticket is for a different event. Refuse entry. The ticket was not used."),
    UNKNOWN_TICKET(Alert.WARNING,
            "Unknown ticket: this code matches no issued ticket. Refuse entry; it may be forged or mistyped."),
    ALREADY_USED(Alert.CRITICAL,
            "Already used: this ticket was admitted before. Refuse entry and call a supervisor; "
                    + "it may be a copied ticket."),
    NOT_ASSIGNED(Alert.WARNING,
            "You are not assigned to an event and gate. Ask your supervisor to assign you, then scan again. "
                    + "The ticket was not used.");

    /** How urgent a scan result is, for the agent's screen and for the audit log level. */
    public enum Alert {
        /** Normal admission. */
        NONE,
        /** Harmless mistake; redirect the holder. */
        NOTICE,
        /** Refusal that needs attention. */
        WARNING,
        /** Possible fraud (ticket replay); a supervisor should intervene. */
        CRITICAL
    }

    private final Alert alert;
    private final String message;

    AdmissionResult(Alert alert, String message) {
        this.alert = alert;
        this.message = message;
    }

    public boolean admitted() {
        return this == ADMITTED;
    }

    public Alert alert() {
        return alert;
    }

    public String message() {
        return message;
    }
}
