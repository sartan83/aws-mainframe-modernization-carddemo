package com.carddemo.online.extensions.mq;

import com.carddemo.common.CardDemoClock;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Migration of COBOL {@code CODATE01.cbl} (MQ-triggered system date/time request/reply).
 *
 * <p>Formats {@code SYSTEM DATE : MM-dd-yyyySYSTEM TIME : HH:mm:ss} mirroring
 * {@code EXEC CICS FORMATTIME MMDDYYYY DATESEP('-') TIME TIMESEP}.
 * Default reply queue: {@code CARD.DEMO.REPLY.DATE}.
 */
@Service
public class MqDateService {

    public static final int DEFAULT_MAX_BATCH = 500;
    private static final DateTimeFormatter MM_DD_YYYY = DateTimeFormatter.ofPattern("MM-dd-yyyy");
    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final CardDemoClock clock;
    private final CardDemoMessageTransport transport;

    public MqDateService(CardDemoClock clock, CardDemoMessageTransport transport) {
        this.clock = clock;
        this.transport = transport;
    }

    public DateReplyResult evaluate() {
        String date = clock.today().format(MM_DD_YYYY);
        String time = clock.currentTime().format(HH_MM_SS);
        String payload = "SYSTEM DATE : " + date + "SYSTEM TIME : " + time;
        return new DateReplyResult(date, time, payload);
    }

    public CardDemoMessage requestReply(String rawRequest) {
        CardDemoMessage request = CardDemoMessage.request(
                CardDemoMessageTransport.QUEUE_DATE_REQUEST,
                CardDemoMessageTransport.QUEUE_DATE_REPLY,
                rawRequest == null ? "" : rawRequest);
        transport.send(CardDemoMessageTransport.QUEUE_DATE_REQUEST, request);
        List<CardDemoMessage> replies = processQueue(
                CardDemoMessageTransport.QUEUE_DATE_REQUEST,
                CardDemoMessageTransport.QUEUE_DATE_REPLY);
        return replies.isEmpty()
                ? CardDemoMessage.reply(request, CardDemoMessageTransport.QUEUE_DATE_REPLY, "")
                : replies.get(replies.size() - 1);
    }

    public List<CardDemoMessage> processQueue(String requestQueue, String defaultReplyQueue) {
        String reqQ = (requestQueue == null || requestQueue.isBlank())
                ? CardDemoMessageTransport.QUEUE_DATE_REQUEST
                : requestQueue;
        String repQ = (defaultReplyQueue == null || defaultReplyQueue.isBlank())
                ? CardDemoMessageTransport.QUEUE_DATE_REPLY
                : defaultReplyQueue;

        List<CardDemoMessage> requests = transport.drain(reqQ, DEFAULT_MAX_BATCH);
        List<CardDemoMessage> replies = new ArrayList<>(requests.size());
        for (CardDemoMessage req : requests) {
            DateReplyResult result = evaluate();
            CardDemoMessage reply = CardDemoMessage.reply(req, repQ, result.replyPayload());
            transport.send(reply.queueName(), reply);
            replies.add(reply);
        }
        return replies;
    }

    public record DateReplyResult(String systemDate, String systemTime, String replyPayload) {
    }
}
