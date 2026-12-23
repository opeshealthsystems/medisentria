# The sign-in service, prepared for this package so that it starts quickly and the same way every time. An exact release: change both parts together, after reading its upgrade notes.
FROM keycloak/keycloak:26.8.4@sha256:2fb894a2f22d48cecaf538fa7c552e6cbd8958dbd4f39f5c2718fbdf37778b17
# No administration or account web pages at all: accounts are managed with deploy/accounts.sh on the server.
ENV KC_DB=postgres KC_HTTP_RELATIVE_PATH=/auth KC_CACHE=local KC_FEATURES_DISABLED=admin,account
RUN /opt/keycloak/bin/kc.sh build
