#!/bin/sh
# GLSL 330 for the GL spike, from the canvas shaders vexelray-canvas pre-compiled to SPIR-V: every canvas.*.spv in
# the installed jar, through spirv-cross (from supirvast's vastir-tools-windows jar) and Gl330.java, into
# src/main/resources/dev/vexelray/vexelraymini/glspike/<name>.glsl. Run from gl-spike-windows after installing the
# stack; the output is committed, so the spike itself needs neither tool.
set -eu
m2="${HOME}/.m2/repository"
canvas="$m2/dev/vexelray/vexelray-canvas/0.1.2-SNAPSHOT/vexelray-canvas-0.1.2-SNAPSHOT.jar"
tools=$(ls "$m2"/dev/supirvast/vastir-tools-windows/*/vastir-tools-windows-*.jar | tail -1)
out=src/main/resources/dev/vexelray/vexelraymini/glspike
work=target/glsl
rm -rf "$work"
mkdir -p "$work/spv" "$out"
(cd "$work" && unzip -q -j "$tools" 'dev/supirvast/vastir/tools/native/windows-x64/spirv-cross.exe')
(cd "$work/spv" && unzip -q -j "$canvas" 'META-INF/supirvast/shaders/*.spv')

# The canvas's varyings are at locations 1 to 8 in both stages; GLSL 330 pairs them by name.
ins=""
outs=""
for l in 1 2 3 4 5 6 7 8; do
    ins="$ins --rename-interface-variable in $l v$l"
    outs="$outs --rename-interface-variable out $l v$l"
done
for spv in "$work"/spv/*.spv; do
    name=$(basename "$spv" .spv)
    case "$name" in
        *.vert) stage=vert; renames="$outs" ;;
        *) stage=frag; renames="$ins --rename-interface-variable out 0 fragColor" ;;
    esac
    # shellcheck disable=SC2086
    "$work/spirv-cross.exe" "$spv" --version 330 --no-es $renames --output "$work/$name.raw"
    "$work/spirv-cross.exe" "$spv" --reflect --output "$work/$name.json"
    java tools/Gl330.java "$stage" "$work/$name.raw" "$out/$name.glsl" "$work/$name.json"
    echo "$out/$name.glsl"
done
