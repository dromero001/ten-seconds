package io.github.dromero001.tenseconds.fraud;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.UUID;

/**
 * Three months of invented customers, some of them deceived, to count how much fraud the rules see and how many honest payments they
 * disturb. The habits below are guesses written before looking at the result; they say nothing about real fraud.
 */
final class InventedLives {

    enum Kind { HONEST, FAKE_BANK_CALL, FAKE_SALE, STOLEN_ACCESS, BORROWED_ACCOUNT }

    /** What happened with the payments of one kind. */
    static final class Count {
        int payments;
        int warned;
        int stopped;
        long cents;
        long noticedCents;
    }

    private record Plan(Instant at, long order, int customer, Kind kind, Iban payee, long cents, int percentOfBalance, NameCheck name,
                        long income) {
    }

    private static final Instant START = Instant.parse("2026-09-01T08:00:00Z");
    private static final int DAYS = 90;

    private final Random random;
    private final InMemory history = new InMemory();
    private final PriorityQueue<Plan> plans = new PriorityQueue<>(Comparator.comparing(Plan::at).thenComparing(Plan::order));
    private final Map<Kind, Count> result = new EnumMap<>(Kind.class);
    private int strangers;
    private Instant now = START;

    private InventedLives(long seed) {
        random = new Random(seed);
    }

    static Map<Kind, Count> live(long seed, int customers) {
        InventedLives lives = new InventedLives(seed);
        for (int i = 0; i < customers; i++) {
            lives.plan(i);
        }
        lives.run(customers);
        return lives.result;
    }

    private static Iban customer(int number) {
        return Iban.withCheckDigits("ES", String.format("9001%016d", number));
    }

    private Iban stranger() {
        return Iban.withCheckDigits("ES", String.format("9002%016d", ++strangers));
    }

    private boolean happens(int percent) {
        return random.nextInt(100) < percent;
    }

    private long between(int fromEuros, int toEuros) {
        return 100L * (fromEuros + random.nextInt(toEuros - fromEuros + 1));
    }

    private Instant someDay() {
        return START.plus(Duration.ofDays(random.nextInt(DAYS))).plus(Duration.ofMinutes(random.nextInt(14 * 60)));
    }

    /** Honest people also get names wrong or write a nickname. */
    private NameCheck honestName() {
        int n = random.nextInt(100);
        return n < 85 ? NameCheck.MATCH : n < 95 ? NameCheck.CLOSE_MATCH : n < 98 ? NameCheck.NO_MATCH : NameCheck.NOT_CHECKED;
    }

    private void pay(Instant at, int who, Kind kind, Iban payee, long cents, int percentOfBalance, NameCheck name) {
        plans.add(new Plan(at, plans.size(), who, kind, payee, cents, percentOfBalance, name, 0));
    }

    private void income(Instant at, int who, long cents) {
        plans.add(new Plan(at, plans.size(), who, Kind.HONEST, stranger(), 0, 0, NameCheck.MATCH, cents));
    }

    private void plan(int who) {
        long salary = between(1_100, 3_200);
        Iban landlord = stranger();
        NameCheck landlordName = honestName();
        boolean pays = happens(60);
        for (int month = 0; month < 3; month++) {
            Instant payday = START.plus(Duration.ofDays(month * 30L)).plus(Duration.ofMinutes(random.nextInt(600)));
            income(payday, who, salary);
            if (pays) {
                pay(payday.plus(Duration.ofHours(random.nextInt(96))), who, Kind.HONEST, landlord, salary * (25 + who % 25) / 100, 0, landlordName);
            }
        }
        List<Iban> friends = new ArrayList<>(List.of(stranger(), stranger(), stranger()));
        for (int i = random.nextInt(25); i >= 0; i--) {
            boolean known = happens(65);
            pay(someDay(), who, Kind.HONEST, known ? friends.get(random.nextInt(3)) : stranger(), between(5, 180), 0, honestName());
        }
        if (happens(12)) { // builders, a car, a deposit
            pay(someDay(), who, Kind.HONEST, stranger(), between(500, 6_000), 0, honestName());
        }
        if (happens(8)) { // savings to an account of their own at another bank
            pay(someDay(), who, Kind.HONEST, stranger(), 0, 60 + random.nextInt(40), NameCheck.MATCH);
        }
        if (happens(5)) { // a group collects for a trip and one of them pays it
            Instant day = someDay();
            income(day, who, between(300, 1_200));
            pay(day.plus(Duration.ofHours(3)), who, Kind.HONEST, stranger(), between(300, 1_200), 0, honestName());
        }
        if (happens(4)) { // settles up with everybody after a dinner
            Instant day = someDay();
            for (int i = 0; i < 6; i++) {
                pay(day.plusSeconds(50L * i), who, Kind.HONEST, i < 3 ? friends.get(i) : stranger(), between(10, 60), 0, honestName());
            }
        }
        if (random.nextInt(1_000) < 15) {
            deceive(who, Kind.values()[1 + random.nextInt(4)]);
        }
    }

    private void deceive(int who, Kind how) {
        Instant at = someDay();
        NameCheck name = happens(60) ? NameCheck.NO_MATCH : NameCheck.MATCH;
        switch (how) {
            case FAKE_BANK_CALL -> pay(at, who, how, stranger(), 0, 50 + random.nextInt(50), name);
            case FAKE_SALE -> pay(at, who, how, stranger(), between(60, 900), 0, happens(30) ? NameCheck.NO_MATCH : NameCheck.MATCH);
            case STOLEN_ACCESS -> {
                for (int i = 4 + random.nextInt(5); i > 0; i--) {
                    pay(at.plusSeconds(40L * i), who, how, stranger(), between(150, 900), 0, name);
                }
            }
            case BORROWED_ACCOUNT -> {
                long cents = between(900, 4_000);
                income(at, who, cents);
                pay(at.plus(Duration.ofMinutes(10 + random.nextInt(300))), who, how, stranger(), cents * (88 + random.nextInt(12)) / 100, 0,
                        NameCheck.MATCH);
            }
            case HONEST -> throw new IllegalArgumentException();
        }
    }

    private void run(int customers) {
        Iban[] ibans = new Iban[customers];
        long[] balance = new long[customers];
        for (int i = 0; i < customers; i++) {
            ibans[i] = customer(i);
            balance[i] = between(100, 6_000);
        }
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        long[] ids = {0};
        FraudCheck check = new FraudCheck(history, Rules.CURRENT, clock, () -> new UUID(0, ++ids[0]));
        while (!plans.isEmpty()) {
            Plan plan = plans.poll();
            now = plan.at();
            Iban payer = ibans[plan.customer()];
            if (plan.income() > 0) {
                balance[plan.customer()] += plan.income();
                history.received(payer, plan.payee(), Money.ofCents(plan.income()), now);
                continue;
            }
            long has = balance[plan.customer()];
            long cents = plan.percentOfBalance() > 0 ? has * plan.percentOfBalance() / 100 : plan.cents();
            if (cents <= 0 || cents > has) {
                continue; // the bank refuses it before looking for fraud
            }
            Money amount = Money.ofCents(cents);
            // the bank counts the same payments our history has, a moment earlier: here there is no moment in between
            Verdict verdict = check.check(new Candidate(now + "/" + payer.value(), payer, plan.payee(), amount, Money.ofCents(has), plan.name(),
                    Optional.empty(), 0)).verdict();
            Count count = result.computeIfAbsent(plan.kind(), _ -> new Count());
            count.payments++;
            count.cents += cents;
            if (verdict != Verdict.ALLOW) {
                count.noticedCents += cents;
            }
            switch (verdict) {
                case ALLOW -> { }
                case WARN -> count.warned++;
                case STOP -> count.stopped++;
            }
            if (verdict != Verdict.STOP) { // we count on nobody listening to a warning
                balance[plan.customer()] -= cents;
                history.sent(payer, plan.payee(), amount, now);
            }
        }
    }
}
