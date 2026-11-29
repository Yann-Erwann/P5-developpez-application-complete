package com.openclassrooms.mddapi.identity.internal;

/**
 * Vue privée du compte renvoyée à son titulaire.
 * @param id identifiant stable du membre
 * @param email adresse de connexion
 * @param username nom public du membre
 */
record AccountProfile(long id, String email, String username) {}
