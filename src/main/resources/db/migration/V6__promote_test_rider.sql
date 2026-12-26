UPDATE app_users
SET role = 'RIDER'
WHERE email = 'rider@tomato.com'
  AND role = 'CUSTOMER';