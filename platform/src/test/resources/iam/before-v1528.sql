-- Companies as they were before V1528, for AccessConversionMigrationTest: one Owner; an older ADMIN who left and two active ones, one with a second role; a clerk with a
-- role of the company's own that is called OWNER; and a company where nobody is active.
insert into tenants(id,name,slug,email,tenant_id) select gen_random_uuid(),'Q'||g,'q'||g,'q'||g||'@x',gen_random_uuid() from generate_series(1,4) g;
insert into roles(tenant_id,name) select id,n from tenants, unnest(array['ADMIN','EMPLOYEE','OWNER']) n where slug like 'q%' on conflict do nothing;
insert into role_permissions select r.id,p.id from roles r, permissions p where r.name='ADMIN' and r.tenant_id in (select id from tenants where slug like 'q%') on conflict do nothing;
insert into role_permissions select r.id,p.id from roles r, permissions p where r.name in('OWNER') and p.name in ('FUEL_READ','USER_READ') and r.tenant_id in (select id from tenants where slug like 'q%');
insert into role_permissions select r.id,p.id from roles r, permissions p where r.name in('EMPLOYEE') and p.name in ('INVOICE_READ') and r.tenant_id in (select id from tenants where slug like 'q%');
-- q1: one owner; q2: inactive oldest admin, two active admins, one with two roles; q3: employee+admin; q4: nobody active
insert into users(tenant_id,email,password_hash,first_name,last_name,created_at,status,email_verified) select t.id,v.e,v.h,'a','b',now()-v.d*interval '1 day',v.s,v.ver from tenants t join (values
('q1','Same@x.co','H1',9,'ACTIVE',true),('q2','old@x.co','H2',9,'INACTIVE',true),('q2','same@x.co','H1',8,'ACTIVE',true),('q2','two@x.co','H4',7,'ACTIVE',true),('q2','e@x.co','H5',6,'ACTIVE',false),
('q3','same@x.co','H3',5,'ACTIVE',true),('q3','un@x.co','H6',9,'ACTIVE',false),('q4','gone@x.co','H7',3,'INACTIVE',true)) v(t,e,h,d,s,ver) on v.t=t.slug;
insert into user_roles select u.id,r.id from users u join roles r on r.tenant_id=u.tenant_id where (r.name='ADMIN' and u.email not in ('e@x.co','un@x.co')) or (r.name='EMPLOYEE' and u.email in ('e@x.co','un@x.co','two@x.co')) or (r.name='OWNER' and u.email='e@x.co');
insert into user_invitations(tenant_id,email,first_name,last_name,role_id,invited_by,token_hash,expires_at) select r.tenant_id,'i@x.co','a','b',r.id,(select id from users where email='two@x.co'),'h',now() from roles r join tenants t on t.id=r.tenant_id where t.slug='q2' and r.name='ADMIN';
