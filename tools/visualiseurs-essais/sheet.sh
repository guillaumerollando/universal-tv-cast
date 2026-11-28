#!/bin/sh
# sheet.sh nom : planche de 3 images (2 s, 6 s, 10 s) d'une vidéo de style
ffmpeg -nostdin -v error -y -i out/$1.mp4 -vf "select='eq(n\,50)+eq(n\,150)+eq(n\,250)',scale=640:-1,tile=3x1" -frames:v 1 out/$1.png
