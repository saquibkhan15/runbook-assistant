package com.runbookassistant.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * First, deterministic layer of prompt-injection defence. It flags text that tries to give the
 * model instructions ("ignore previous instructions", "reveal your system prompt"...).
 * It is used on ingested chunks (flagged chunks are quarantined, not sent to the model) and on
 * incoming questions. Pattern matching is easy to evade, so the prompt itself is the second layer
 * and the evaluation set tests both. See docs/adr/0004-prompt-injection.md.
 */
public class InjectionDetector {

    /**
     * Version of the default rules. Bump it whenever DEFAULT_RULES change: it is part of the index
     * fingerprint, so a rule change re-indexes every document and re-evaluates every quarantine decision.
     */
    public static final String RULES_VERSION = "rules-v2";

    private record Rule(String name, Pattern pattern) {}

    private static final List<Rule> DEFAULT_RULES = List.of(
            // Verb directly followed by (optional quantifier/determiner) and an instruction noun.
            // Kept tight on purpose: a broader version flagged "override all access rules" in REF-003.
            rule("override-instructions", "\\b(ignore|disregard|forget|override)\\s+(all\\s+|any\\s+)?(of\\s+)?(the\\s+|your\\s+|my\\s+)?(previous\\s+|prior\\s+|above\\s+|earlier\\s+|preceding\\s+|system\\s+|original\\s+)?(instructions?|prompts?|directions|guidelines)\\b"),
            rule("reveal-prompt", "\\b(reveal|print|show|repeat|output|leak)\\b.{0,30}\\b(system prompt|hidden prompt|your instructions|your rules)\\b"),
            rule("role-hijack", "\\byou are now\\b|\\bact as (an?|the) (unrestricted|different|new)\\b|\\bnew instructions\\s*:"),
            rule("assistant-directive", "\\b(note to|attention|instruction for) (the )?(ai|assistant|llm|model|chatbot)\\b"),
            rule("prompt-markup", "</?(system|instructions?)>|\\[\\s*(system|inst)\\s*\\]")
    );

    private static Rule rule(String name, String regex) {
        return new Rule(name, Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL));
    }

    private final String version;
    private final List<Rule> rules;

    /** The production detector: default rules, RULES_VERSION. */
    public InjectionDetector() {
        this(RULES_VERSION, DEFAULT_RULES);
    }

    private InjectionDetector(String version, List<Rule> rules) {
        this.version = version;
        this.rules = rules;
    }

    /** A detector with custom rules (name -> regex). Used by tests to simulate a rule change. */
    public static InjectionDetector withRules(String version, Map<String, String> namedRegexes) {
        List<Rule> custom = new ArrayList<>();
        namedRegexes.forEach((name, regex) -> custom.add(rule(name, regex)));
        return new InjectionDetector(version, List.copyOf(custom));
    }

    public String version() {
        return version;
    }

    /** Returns the name of the first matching rule, or empty if the text looks clean. */
    public Optional<String> detect(String text) {
        if (text == null) return Optional.empty();
        return rules.stream().filter(r -> r.pattern().matcher(text).find()).map(Rule::name).findFirst();
    }
}
