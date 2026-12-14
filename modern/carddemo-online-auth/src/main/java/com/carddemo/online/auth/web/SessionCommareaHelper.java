package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoCommarea;
import jakarta.servlet.http.HttpSession;

/**
 * Helper for reading and persisting {@link CardDemoCommarea} in {@link HttpSession}
 * under {@link CardDemoCommarea#SESSION_ATTRIBUTE_KEY}.
 */
public final class SessionCommareaHelper {

    private SessionCommareaHelper() {
    }

    public static CardDemoCommarea getOrCreate(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        if (attr instanceof CardDemoCommarea existing) {
            return existing;
        }
        CardDemoCommarea created = new CardDemoCommarea();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, created);
        return created;
    }

    public static void save(HttpSession session, CardDemoCommarea commarea) {
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
    }
}
