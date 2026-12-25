package io.github.dromero001.tenseconds.domain;

/** Who owns an account. People and companies are compared with different rules (EPC288-23 v1.0, II). */
public record Holder(String name, Kind kind) {

    public enum Kind { PERSON, COMPANY }

    public static Holder person(String name) {
        return new Holder(name, Kind.PERSON);
    }

    public static Holder company(String name) {
        return new Holder(name, Kind.COMPANY);
    }
}
