#!/bin/bash
# Add a new user to SmartMail Digest.
# Usage: ./scripts/add_user.sh "email@domain.com" "imap-password"
#        ./scripts/add_user.sh  (interactive mode)

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")/.." && pwd)"

if [ ! -f "$SCRIPT_DIR/.env" ]; then
    echo "ERROR: .env not found at $SCRIPT_DIR/.env"; exit 1
fi

source "$SCRIPT_DIR/.env"

# Interactive mode if no arguments
if [ -z "$1" ] || [ -z "$2" ]; then
    echo "=== SmartMail Digest — Add User ==="
    echo ""
    read -p "Email address: " EMAIL
    if [ -z "$EMAIL" ]; then
        echo "ERROR: Email cannot be empty"; exit 1
    fi
    read -s -p "IMAP password: " PASSWORD
    echo ""
    if [ -z "$PASSWORD" ]; then
        echo "ERROR: Password cannot be empty"; exit 1
    fi
else
    EMAIL="$1"
    PASSWORD="$2"
fi

echo "Encrypting password..."
# Escape special JSON characters in password
ESCAPED_PW=$(printf '%s' "$PASSWORD" | python3 -c 'import sys,json; print(json.dumps(sys.stdin.read()), end="")')
# Use the running app's REST API for reliable encryption
ENCRYPTED=$(curl -s -X POST http://localhost:8080/api/digest/encrypt \
    -H "Content-Type: application/json" \
    -d "{\"password\":$ESCAPED_PW}" 2>/dev/null | python3 -c "import sys,json; print(json.load(sys.stdin).get('encrypted',''))" 2>/dev/null)

if [ -z "$ENCRYPTED" ]; then
    echo "ERROR: Encryption failed. Make sure the app is running (port 8080)."; exit 1
fi

echo "Adding user to database..."
PGPASSWORD="$DB_PASSWORD" psql -h localhost -U "$DB_USERNAME" -d smart_mail_digest -c "
INSERT INTO users (email, imap_password_encrypted, is_active, created_at)
VALUES ('$EMAIL', '$ENCRYPTED', true, NOW())
ON CONFLICT (email) DO UPDATE
SET imap_password_encrypted = EXCLUDED.imap_password_encrypted, is_active = true;"

echo ""
echo "SUCCESS: User '$EMAIL' added/updated."
echo "Next digest (9 AM) will include them."
echo "Manual trigger: curl -X POST http://localhost:8080/api/digest/trigger"