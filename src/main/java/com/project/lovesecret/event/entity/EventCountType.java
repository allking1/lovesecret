package com.project.lovesecret.event.entity;

/** How an event counts (SPEC BR-EV-2, BR-EV-10). */
public enum EventCountType {
    /** Day N, the origin being day 1; a milestone every {@code event.day-milestone-step} days (BR-EV-3). */
    DAY,
    /** Whole months from the origin (BR-EV-4, BR-EV-5). */
    MONTH,
    /** Whole years from the origin (BR-EV-4, BR-EV-5). */
    YEAR,
    /** A birthday: yearly milestones like {@link #YEAR}, shown as days since the last birthday (BR-EV-10). */
    BIRTHDAY
}
