#!/bin/sh
# Nombre anterior del instalador. Se conserva para no romper instrucciones viejas.
exec sh "$(dirname "$0")/hooks/instalar.sh"
