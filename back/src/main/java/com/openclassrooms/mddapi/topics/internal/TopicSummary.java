package com.openclassrooms.mddapi.topics.internal;

/**
 * Thème du catalogue présenté au membre connecté.
 * @param id identifiant du thème
 * @param name libellé affiché
 * @param description description du thème
 * @param subscribed vrai si ce membre suit le thème
 */
record TopicSummary(long id, String name, String description, boolean subscribed) {
}
