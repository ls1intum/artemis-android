#!/bin/bash

serverUrl=$1

# A bracket expression rather than \w: not every regex library behind [[ =~ ]] knows \w, and where it
# does not, the old pattern still matched with an empty token.
jwtRegex="jwt=([A-Za-z0-9._-]+)"

# Artemis reports itself healthy before it has created the internal admin: the admin is created
# when the lazily initialised UserService is constructed, which happens in the deferred bean
# initialisation after startup. A login in that window is refused with 401, so retry until the
# server hands out a JWT instead of continuing without one, which left the run without test users.
adminJwt=""
for attempt in $(seq 1 90)
do
  responseHeaders=$(
    curl -s --connect-timeout 5 --max-time 10 -X POST http://"$serverUrl"/api/core/public/authenticate \
      -H "Content-Type: application/json" \
      -d '{"username":"artemis_admin","password":"artemis_admin","rememberMe":true}' \
      -i
  )

  if [[ $responseHeaders =~ $jwtRegex ]]
  then
    adminJwt=${BASH_REMATCH[1]}
    echo "Logged in as artemis_admin after ${attempt} attempt(s)"
    break
  fi

  sleep 2
done

if [[ -z $adminJwt ]]
then
  echo "Could not log in as artemis_admin, so the test users cannot be created" >&2
  exit 1
fi

# "internal" has to be set: the server only hashes and stores the supplied password for internal
# users, so without it the account is created with a null password and every later login is a 401.
for i in 1 2 3
do
  status=$(
    curl -s --connect-timeout 5 --max-time 30 -o /dev/stderr -w "%{http_code}" -X POST http://"$serverUrl"/api/account/admin/users \
    -H "Content-Type: application/json" \
    -H "Cookie: jwt=${adminJwt};" \
    -d '{"authorities":["ROLE_USER"],"login":"aa0'${i}'aaa","email":"test_user'${i}'@example.com","firstName":"Test","lastName":"User'${i}'","guidedTourSettings":[],"groups":["default"],"internal":true,"password":"test_user_'${i}'_password"}'
  )

  if [[ $status != 2* ]]
  then
    echo "Creating the test user aa0${i}aaa failed with HTTP ${status}" >&2
    exit 1
  fi
done
