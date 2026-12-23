package com.opeshealth.medisentria.foundation.settings;

/**
 * The catalogue of values administrators may change in the application. Each has a national floor and ceiling that no organisation can pass, and a safe default equal to the value the
 * platform used before the setting existed. Legal and safety invariants (row-level security, audit, the self-approval ban, suspension enforcement) are deliberately not here.
 */
public enum Setting {
    SMALL_COUNT_THRESHOLD("disclosure.small-count-threshold", "DISCLOSURE", "COUNT", 5, 5, 20, true,
        "Small-count hiding threshold", "Seuil de masquage des petits effectifs",
        "Counts above zero and below this number are hidden from reports. It can only be raised.",
        "Les effectifs supérieurs à zéro et inférieurs à ce nombre sont masqués dans les rapports. Il peut seulement être relevé."),
    FEED_STALE_DAYS("freshness.stale-after-days", "FRESHNESS", "DAYS", 7, 1, 31, false,
        "Days before a data feed is marked stale", "Jours avant qu’un flux de données soit signalé comme ancien",
        "A data source that has sent nothing for longer than this is shown as stale.",
        "Une source qui n’a rien envoyé depuis plus longtemps que ce délai est signalée comme ancienne."),
    STOCK_STALE_DAYS("supply.stock-stale-days", "SUPPLY", "DAYS", 35, 7, 90, false,
        "Days before a stock report is too old", "Jours avant qu’un rapport de stock soit périmé",
        "A stock position observed longer ago than this is shown as stale and not as in stock.",
        "Un état de stock observé avant ce délai est signalé comme ancien et non comme disponible."),
    EXPIRY_RISK_DAYS("supply.expiry-risk-days", "SUPPLY", "DAYS", 90, 30, 365, false,
        "Expiry warning window", "Fenêtre d’alerte de péremption",
        "Stock expiring within this many days is flagged as at risk of expiry.",
        "Un stock qui expire dans ce nombre de jours est signalé à risque de péremption."),
    MIN_DAYS_OF_STOCK("supply.min-days-of-stock", "SUPPLY", "DAYS", 30, 7, 90, false,
        "Low stock level", "Niveau de stock bas",
        "Fewer days of stock than this is shown as understocked.",
        "Moins de jours de stock que ce nombre est signalé comme sous-stock."),
    MAX_DAYS_OF_STOCK("supply.max-days-of-stock", "SUPPLY", "DAYS", 180, 91, 730, false,
        "Overstock level", "Niveau de surstock",
        "More days of stock than this is shown as overstocked.",
        "Plus de jours de stock que ce nombre est signalé comme surstock."),
    SUPPORT_HOURS_CRITICAL("support.response-hours-critical", "SUPPORT", "HOURS", 1, 1, 4, false,
        "Response target: critical support case", "Délai de réponse : dossier d’assistance critique",
        "Hours allowed to classify a critical support case. Applies to cases opened after approval.",
        "Heures allouées pour classer un dossier critique. S’applique aux dossiers ouverts après l’approbation."),
    SUPPORT_HOURS_HIGH("support.response-hours-high", "SUPPORT", "HOURS", 4, 1, 24, false,
        "Response target: high support case", "Délai de réponse : dossier d’assistance élevé",
        "Hours allowed to classify a high-severity support case. Applies to cases opened after approval.",
        "Heures allouées pour classer un dossier de gravité élevée. S’applique aux dossiers ouverts après l’approbation."),
    SUPPORT_HOURS_MEDIUM("support.response-hours-medium", "SUPPORT", "HOURS", 24, 4, 72, false,
        "Response target: medium support case", "Délai de réponse : dossier d’assistance moyen",
        "Hours allowed to classify a medium-severity support case. Applies to cases opened after approval.",
        "Heures allouées pour classer un dossier de gravité moyenne. S’applique aux dossiers ouverts après l’approbation."),
    SUPPORT_HOURS_LOW("support.response-hours-low", "SUPPORT", "HOURS", 72, 24, 168, false,
        "Response target: low support case", "Délai de réponse : dossier d’assistance faible",
        "Hours allowed to classify a low-severity support case. Applies to cases opened after approval.",
        "Heures allouées pour classer un dossier de faible gravité. S’applique aux dossiers ouverts après l’approbation."),
    OFFLINE_CLOCK_SKEW_HOURS("offline.max-clock-difference-hours", "OFFLINE", "HOURS", 24, 1, 24, false,
        "Device clock difference allowed", "Écart d’horloge autorisé pour un appareil",
        "Offline work from a device whose clock differs more than this is rejected.",
        "Le travail hors ligne d’un appareil dont l’horloge s’écarte davantage est rejeté."),
    OFFLINE_BUNDLE_DAYS("offline.data-bundle-days", "OFFLINE", "DAYS", 7, 1, 7, false,
        "Life of offline reference data", "Durée de validité des données hors ligne",
        "How long reference data downloaded to a device stays valid.",
        "Durée pendant laquelle les données de référence téléchargées sur un appareil restent valables."),
    OFFLINE_ENROLMENT_DAYS("offline.max-enrolment-days", "OFFLINE", "DAYS", 366, 1, 366, false,
        "Longest device enrolment", "Durée maximale d’inscription d’un appareil",
        "The longest period a new device may be enrolled for. Existing enrolments keep their end date.",
        "Durée maximale d’inscription d’un nouvel appareil. Les inscriptions existantes gardent leur date de fin."),
    MAX_GRANT_DAYS("access.max-grant-days", "ACCESS", "DAYS", 366, 1, 366, false,
        "Longest access grant", "Durée maximale d’un droit d’accès",
        "The longest period an access grant may be requested or approved for. Existing approved grants keep their end date.",
        "Durée maximale d’un droit d’accès demandé ou approuvé. Les droits déjà approuvés gardent leur date de fin."),
    UNUSUAL_REPORT_FACTOR("reporting.unusual-factor", "REPORTING", "TIMES", 3, 2, 10, false,
        "Unusual report: how many times the usual figure", "Rapport inhabituel : combien de fois le chiffre habituel",
        "A facility’s monthly cases are flagged when they are this many times above or below its usual month (the median of its last 12 reported months).",
        "Les cas mensuels d’une formation sont signalés lorsqu’ils sont ce nombre de fois au-dessus ou en dessous de son mois habituel (médiane de ses 12 derniers mois déclarés)."),
    UNUSUAL_REPORT_MIN_CASES("reporting.unusual-min-cases", "REPORTING", "COUNT", 10, 1, 1000, false,
        "Unusual report: smallest difference", "Rapport inhabituel : plus petit écart",
        "A difference of fewer cases than this is never flagged as unusual.",
        "Un écart inférieur à ce nombre de cas n’est jamais signalé comme inhabituel."),
    MALARIA_FOLLOW_UP_DAYS("malaria.follow-up-days", "REPORTING", "DAYS", 28, 7, 90, false,
        "Malaria follow-up due", "Échéance du suivi paludisme",
        "A confirmed malaria case with no outcome and no follow-up is shown as overdue when it started more than this many days ago.",
        "Un cas confirmé de paludisme sans issue ni suivi est signalé en retard lorsqu’il a débuté il y a plus de ce nombre de jours."),
    INTAKE_VERSION_1_0("notification-intake.accept-version-1-0", "REPORTING", "YESNO", 1, 0, 1, false,
        "Received notifications: accept message version 1.0", "Notifications reçues : accepter la version 1.0 des messages",
        "Version 1.0 is a notification from another system. When not accepted, new ones are refused; a repeat of one already received still gets its answer.",
        "La version 1.0 est une notification d’un autre système. Si elle n’est pas acceptée, les nouvelles sont refusées ; la répétition d’un message déjà reçu obtient toujours sa réponse."),
    INTAKE_VERSION_1_1("notification-intake.accept-version-1-1", "REPORTING", "YESNO", 1, 0, 1, false,
        "Received notifications: accept message version 1.1 (corrections)", "Notifications reçues : accepter la version 1.1 des messages (corrections)",
        "Version 1.1 corrects a notification received earlier. When not accepted, the sender must tell you about changes another way.",
        "La version 1.1 corrige une notification déjà reçue. Si elle n’est pas acceptée, l’émetteur doit vous signaler les changements autrement."),
    MALARIA_AGE_SEX("malaria.age-sex-from-patient-register", "REPORTING", "YESNO", 0, 0, 1, false,
        "Malaria report: use the patient register for age and sex", "Rapport paludisme : utiliser le registre des patients pour l’âge et le sexe",
        "When allowed, reports count cases by age group and sex using the patient register. Only grouped, rounded counts are shown. Agree this use of identity data with your privacy officer first.",
        "Si autorisé, les rapports comptent les cas par groupe d’âge et par sexe à l’aide du registre des patients. Seuls des effectifs groupés et arrondis sont affichés. Convenez d’abord de cet usage avec votre responsable de la vie privée."),
    ONE_HEALTH_ALERT_DAYS("one-health.alert-window-days", "REPORTING", "DAYS", 14, 1, 60, false,
        "Human and animal alert: days apart", "Alerte humaine et animale : écart en jours",
        "A checked human signal and a checked animal signal in the same district raise an alert when they were observed at most this many days apart.",
        "Un signal humain et un signal animal vérifiés dans le même district déclenchent une alerte s’ils ont été observés à ce nombre de jours d’écart au plus."),
    ORG_UNIT_CODES_REQUIRED("reporting.recipient-codes-required", "REPORTING", "YESNO", 0, 0, 1, false,
        "Government reports: always need an approved recipient code", "Rapports officiels : toujours exiger un code approuvé du destinataire",
        "When yes, every recipient, the test receiver included, needs an approved organisation unit code before a report can be prepared. A real DHIS2 connection always needs one, whatever is chosen here.",
        "Si oui, chaque destinataire, y compris le récepteur de test, exige un code d’unité d’organisation approuvé avant la préparation d’un rapport. Une vraie connexion DHIS2 en exige toujours un, quel que soit ce choix."),
    UNMAPPED_FACILITIES_BLOCK("reporting.unmapped-facilities-block", "REPORTING", "YESNO", 0, 0, 1, false,
        "Government reports: facilities without a recipient code stop the report", "Rapports officiels : les formations sans code du destinataire bloquent le rapport",
        "When yes, a report for an area or the whole organisation is refused while one of its facilities has no approved code. When no, those facilities are left out of the figures and listed on the report, which then needs a reviewer to allow a partial report.",
        "Si oui, un rapport pour une zone ou toute l’organisation est refusé tant qu’une de ses formations n’a pas de code approuvé. Si non, ces formations sont exclues des chiffres et listées sur le rapport, qui doit alors être autorisé comme rapport partiel par un réviseur."),
    FACILITY_MALARIA_WEEKLY("malaria.facility-report-weekly", "REPORTING", "YESNO", 0, 0, 1, false,
        "Facility malaria report: by week", "Rapport paludisme de la formation : par semaine",
        "When yes, facility malaria reports cover one ISO week (Monday to Sunday). When no, they cover one month. Reports already prepared do not change. Only monthly reports can become a government report.",
        "Si oui, les rapports paludisme des formations couvrent une semaine ISO (du lundi au dimanche). Si non, ils couvrent un mois. Les rapports déjà préparés ne changent pas. Seuls les rapports mensuels peuvent devenir un rapport officiel.");

    public final String key, group, unit, nameEn, nameFr, descriptionEn, descriptionFr;
    public final int defaultValue, floor, ceiling;
    public final boolean raiseOnly;

    Setting(String key, String group, String unit, int defaultValue, int floor, int ceiling, boolean raiseOnly, String nameEn, String nameFr, String descriptionEn, String descriptionFr) {
        this.key = key; this.group = group; this.unit = unit; this.defaultValue = defaultValue; this.floor = floor; this.ceiling = ceiling; this.raiseOnly = raiseOnly;
        this.nameEn = nameEn; this.nameFr = nameFr; this.descriptionEn = descriptionEn; this.descriptionFr = descriptionFr;
    }

    public boolean allows(long value) { return value >= floor && value <= ceiling; }

    public static Setting of(String key) {
        for (Setting s : values()) if (s.key.equals(key)) return s;
        throw new IllegalArgumentException("Invalid setting");
    }
}
