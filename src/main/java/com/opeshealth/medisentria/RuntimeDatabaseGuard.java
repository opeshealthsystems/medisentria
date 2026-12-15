package com.opeshealth.medisentria;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Fail closed on accidental privileged runtime connections or missing forced RLS. */
@Component
class RuntimeDatabaseGuard implements InitializingBean {
    private final JdbcTemplate db;
    RuntimeDatabaseGuard(JdbcTemplate db) { this.db=db; }

    @Override public void afterPropertiesSet() { verify(db); }

    static void verify(JdbcTemplate db) {
        Boolean safe=db.queryForObject("""
            select current_user='medisentria_runtime' and session_user=current_user
                and r.rolcanlogin and not (r.rolsuper or r.rolbypassrls or r.rolcreaterole
                    or r.rolcreatedb or r.rolreplication)
                and not exists(select 1 from pg_auth_members m where m.member=r.oid)
                and current_setting('row_security')='on'
                and current_schema()='public'
                and current_setting('session_replication_role')='origin'
                and exists(select 1 from pg_class c
                    join pg_trigger t on t.tgrelid=c.oid
                    join pg_proc p on p.oid=t.tgfoid
                    where c.relnamespace='public'::regnamespace
                        and c.relname='episode_evidence' and c.relkind='r'
                        and t.tgname='require_next_evidence_revision'
                        and not t.tgisinternal and t.tgenabled in ('O','A')
                        and t.tgtype=7 and t.tgqual is null and t.tgnargs=0
                        and p.pronamespace='public'::regnamespace
                        and p.proname='require_next_episode_evidence_revision'
                        and not p.prosecdef
                        and p.prolang=(select oid from pg_language where lanname='plpgsql')
                        and p.proconfig=array['search_path=pg_catalog']
                        -- SHA-256 of the V13 function body, trimming only boundary whitespace.
                        and encode(sha256(convert_to(btrim(p.prosrc,chr(10)||chr(13)||chr(9)||' '),
                            'UTF8')),'hex')='f942b17f77860f6385513a2358954979ea857b9f8ab457bbd214448bfca6b9bb')
                -- V1/V2 append-only triggers must protect both tables, including the
                -- episode_id UPDATE privilege required solely for row locking.
                and (select count(*)=2 from pg_trigger t
                    join pg_proc p on p.oid=t.tgfoid
                    where (t.tgrelid,t.tgname::text) in (
                        ('public.episode'::regclass,'immutable_episode'),
                        ('public.episode_evidence'::regclass,'immutable_evidence'))
                    and not t.tgisinternal and t.tgenabled in ('O','A')
                    and t.tgtype=27 and t.tgqual is null and t.tgnargs=0
                    and t.tgattr::text=''
                    and p.pronamespace='public'::regnamespace
                    and p.proname='deny_evidence_mutation' and not p.prosecdef
                    and p.prolang=(select oid from pg_language where lanname='plpgsql')
                    and btrim(p.prosrc,chr(10)||chr(13)||chr(9)||' ')
                        = $$begin raise exception 'Evidence is append-only'; end;$$)
                and not has_schema_privilege(current_user,'public','CREATE')
                and not has_database_privilege(current_user,current_database(),'CREATE')
                and (select count(*)=2 and bool_and(c.relrowsecurity and c.relforcerowsecurity and c.relowner<>r.oid)
                    from pg_class c where c.relnamespace='public'::regnamespace
                    and c.relname in ('episode','episode_evidence') and c.relkind='r')
                -- V1 NOT NULL guarantees are required for SQL predicates and event replay.
                -- PostgreSQL 18 can retain an unvalidated NOT NULL constraint; reject it too.
                and (select count(*)=13 from pg_attribute a
                    where a.attrelid='public.episode_evidence'::regclass
                        and a.attnum>0 and not a.attisdropped and a.attnotnull
                        and a.attname::text in ('tenant_id','facility_id','episode_id','revision',
                            'event_id','code_system','code_version','disease_code','recorded_classification',
                            'evidence_ref','retracted','actor','recorded_at')
                        and exists(select 1 from pg_constraint k where k.conrelid=a.attrelid
                            and k.contype='n' and k.conkey=array[a.attnum]
                            and k.convalidated and k.conenforced))
                -- V1 check predicates protect the positive revision and recorded classification contract.
                -- Reject missing, weakened, disabled or unvalidated checks, not merely renamed ones.
                and (select count(distinct a.attname)=2 from pg_constraint k
                    join pg_attribute a on a.attrelid=k.conrelid and k.conkey=array[a.attnum]
                    where k.conrelid='public.episode_evidence'::regclass and k.contype='c'
                        and k.convalidated and k.conenforced and not k.connoinherit
                        and (a.attname::text,pg_get_expr(k.conbin,k.conrelid,false)) in (
                            ('revision',$$(revision > 0)$$),
                            ('recorded_classification',$$((recorded_classification)::text = ANY ((ARRAY['SUSPECTED'::character varying, 'PROBABLE'::character varying, 'CONFIRMED'::character varying])::text[]))$$),
                            -- A dump/restore can represent the same implicit array casts per element.
                            ('recorded_classification',$$((recorded_classification)::text = ANY (ARRAY[('SUSPECTED'::character varying)::text, ('PROBABLE'::character varying)::text, ('CONFIRMED'::character varying)::text]))$$)))
                -- V1 key invariants are prerequisites for revision continuity and event replay.
                -- Reject missing, deferred, differently scoped or invalid uniqueness constraints.
                and (select count(distinct k.contype)=2 from pg_constraint k
                    join pg_index i on i.indexrelid=k.conindid and i.indrelid=k.conrelid
                    where k.conrelid='public.episode_evidence'::regclass
                        and k.convalidated and k.conenforced and not k.condeferrable
                        and not k.conperiod and i.indisunique and i.indimmediate
                        and i.indisvalid and i.indisready and i.indislive
                        and i.indpred is null and i.indexprs is null
                        and (k.contype,array(select a.attname::text
                            from unnest(k.conkey) with ordinality as key_column(attnum,position)
                            join pg_attribute a on a.attrelid=k.conrelid and a.attnum=key_column.attnum
                            order by key_column.position)) in (
                            ('p',array['tenant_id','facility_id','episode_id','revision']),
                            ('u',array['tenant_id','facility_id','event_id'])))
                -- V1 requires an enforced, validated, immediate tenant/facility-qualified parent FK.
                and exists(select 1 from pg_constraint k
                    join pg_constraint parent on parent.conrelid=k.confrelid and parent.conindid=k.conindid
                    join pg_index i on i.indexrelid=parent.conindid and i.indrelid=parent.conrelid
                    where k.conrelid='public.episode_evidence'::regclass
                        and k.confrelid='public.episode'::regclass and k.contype='f'
                        and k.conenforced and k.convalidated and not k.condeferrable and not k.conperiod
                        and k.confmatchtype='s' and k.confupdtype='a' and k.confdeltype='a'
                        and parent.contype='p' and parent.conenforced and parent.convalidated
                        and not parent.condeferrable and not parent.conperiod
                        and i.indisprimary and i.indisunique and i.indimmediate
                        and i.indisvalid and i.indisready and i.indislive
                        and i.indpred is null and i.indexprs is null
                        and array(select a.attname::text from unnest(k.conkey) with ordinality as c(attnum,pos)
                            join pg_attribute a on a.attrelid=k.conrelid and a.attnum=c.attnum order by c.pos)
                            = array['tenant_id','facility_id','episode_id']
                        and array(select a.attname::text from unnest(k.confkey) with ordinality as c(attnum,pos)
                            join pg_attribute a on a.attrelid=k.confrelid and a.attnum=c.attnum order by c.pos)
                            = array['tenant_id','facility_id','episode_id']
                        and parent.conkey=k.confkey
                        and (select count(*)=4 and bool_and(t.tgisinternal and t.tgenabled in ('O','A'))
                            from pg_trigger t where t.tgconstraint=k.oid))
                -- V2 defines exactly five policies; additional permissive policies can bypass scope.
                and (select count(*)=5 and bool_and(p.polpermissive and p.polroles=array[0::oid]
                    and (p.polrelid,p.polname::text,p.polcmd::text,p.polqual is not null,p.polwithcheck is not null) in (
                        ('public.episode'::regclass,'episode_scoped_select','r',true,false),
                        ('public.episode'::regclass,'episode_scoped_insert','a',false,true),
                        ('public.episode'::regclass,'episode_scoped_lock','w',true,true),
                        ('public.episode_evidence'::regclass,'evidence_scoped_select','r',true,false),
                        ('public.episode_evidence'::regclass,'evidence_scoped_insert','a',false,true))
                    -- V2 requires both scope predicates; metadata alone cannot detect a changed expression.
                    and (p.polqual is null or coalesce(pg_get_expr(p.polqual,p.polrelid,false)=expected.evidence_scope,false))
                    and (p.polwithcheck is null or coalesce(pg_get_expr(p.polwithcheck,p.polrelid,false)=expected.evidence_scope,false)))
                    from pg_policy p cross join (values (
                        $$((tenant_id = (NULLIF(current_setting('medisentria.tenant_id'::text, true), ''::text))::uuid) AND (facility_id = (NULLIF(current_setting('medisentria.facility_id'::text, true), ''::text))::uuid))$$
                    )) expected(evidence_scope)
                    where p.polrelid in ('public.episode'::regclass,'public.episode_evidence'::regclass))
                -- V4-V10 foundation tables are tenant-scoped and append-only.
                and (select count(*)=13 and bool_and(c.relrowsecurity and c.relforcerowsecurity
                    and c.relowner<>r.oid
                    -- V4-V9 attach the same append-only function to every foundation table.
                    and exists(select 1 from pg_trigger t
                        join pg_proc p on p.oid=t.tgfoid
                        where t.tgrelid=c.oid and t.tgname::text='immutable_'||c.relname::text
                        and not t.tgisinternal and t.tgenabled in ('O','A')
                        and t.tgtype=27 and t.tgqual is null and t.tgnargs=0
                        and t.tgattr::text=''
                        and p.oid='public.deny_evidence_mutation()'::regprocedure)
                    -- V10 grants only SELECT and INSERT, without delegation.
                    and has_table_privilege(current_user,c.oid,'SELECT')
                    and has_table_privilege(current_user,c.oid,'INSERT')
                    and not has_any_column_privilege(current_user,c.oid,'UPDATE,REFERENCES')
                    and not has_table_privilege(current_user,c.oid,'DELETE,TRUNCATE,TRIGGER,MAINTAIN')
                    and not has_any_column_privilege(current_user,c.oid,
                        'SELECT WITH GRANT OPTION,INSERT WITH GRANT OPTION')
                    and (select count(*)=2 and bool_and(
                        p.polpermissive and p.polroles=array[0::oid] and (
                            (p.polname::text=c.relname::text||'_scoped_select' and p.polcmd='r'
                                and p.polqual is not null and p.polwithcheck is null)
                            or (p.polname::text=c.relname::text||'_scoped_insert' and p.polcmd='a'
                                and p.polqual is null and p.polwithcheck is not null))
                        -- Foundation policies are tenant-scoped (not facility-scoped).
                        and (p.polqual is null or coalesce(pg_get_expr(p.polqual,p.polrelid,false)=scope.expected,false))
                        and (p.polwithcheck is null or coalesce(pg_get_expr(p.polwithcheck,p.polrelid,false)=scope.expected,false)))
                        from pg_policy p cross join (values (
                            $$(tenant_id = (NULLIF(current_setting('medisentria.tenant_id'::text, true), ''::text))::uuid)$$
                        )) scope(expected) where p.polrelid=c.oid))
                    from pg_class c where c.relnamespace='public'::regnamespace and c.relkind='r'
                    and c.relname in ('audit_event','identity_event','access_grant','access_grant_event',
                        'geography_version','geography_unit','geography_event','facility_submission','facility_event',
                        'terminology_release','terminology_code','terminology_mapping','terminology_active'))
                and has_table_privilege(current_user,'public.episode','SELECT')
                and has_table_privilege(current_user,'public.episode','INSERT')
                and has_column_privilege(current_user,'public.episode','episode_id','UPDATE')
                and not exists(select 1 from pg_attribute a
                    where a.attrelid='public.episode'::regclass and a.attnum>0
                    and not a.attisdropped and a.attname<>'episode_id'
                    and has_column_privilege(current_user,'public.episode',a.attname::text,'UPDATE'))
                and has_table_privilege(current_user,'public.episode_evidence','SELECT')
                and has_table_privilege(current_user,'public.episode_evidence','INSERT')
                -- Runtime evidence privileges are usable but must never be delegable.
                and not has_any_column_privilege(current_user,'public.episode',
                    'SELECT WITH GRANT OPTION,INSERT WITH GRANT OPTION,UPDATE WITH GRANT OPTION')
                and not has_any_column_privilege(current_user,'public.episode_evidence',
                    'SELECT WITH GRANT OPTION,INSERT WITH GRANT OPTION,UPDATE WITH GRANT OPTION')
                and not has_table_privilege(current_user,'public.episode','UPDATE,DELETE,TRUNCATE,TRIGGER,MAINTAIN')
                and not has_any_column_privilege(current_user,'public.episode','REFERENCES')
                and not has_any_column_privilege(current_user,'public.episode_evidence','UPDATE,REFERENCES')
                and not has_table_privilege(current_user,'public.episode_evidence','DELETE,TRUNCATE,TRIGGER,MAINTAIN')
                and not has_table_privilege(current_user,'public.flyway_schema_history','INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER,MAINTAIN')
                and not has_any_column_privilege(current_user,'public.flyway_schema_history','INSERT,UPDATE,REFERENCES')
            from pg_roles r where r.rolname=current_user
            """,Boolean.class);
        if (!Boolean.TRUE.equals(safe)) throw new IllegalStateException("Restricted MEDISENTRIA database role, forced RLS and active evidence revision trigger required");
    }
}
