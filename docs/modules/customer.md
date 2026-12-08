# Customer

M2 implements synthetic profile read and display-name save using the authenticated principal's internal UUID. One primary key per principal makes repeated saves update the same profile. M3 links the profile to a Keycloak subject, and M6 adds operator management and deactivation.
