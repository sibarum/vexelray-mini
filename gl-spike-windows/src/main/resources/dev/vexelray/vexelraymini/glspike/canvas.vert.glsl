#version 330
layout(location = 0) in vec2 _3;
out vec4 v1;
layout(location = 1) in vec4 _5;
out vec2 v2;
layout(location = 2) in vec2 _7;
out vec2 v3;
layout(location = 3) in vec2 _9;
out vec4 v4;
layout(location = 4) in vec4 _11;
out vec4 v5;
layout(location = 5) in vec4 _13;
out vec4 v6;
layout(location = 6) in vec4 _15;
out vec4 v7;
layout(location = 7) in vec4 _17;
flat out int v8;
layout(location = 8) in float _19;

void main()
{
    gl_Position = vec4(_3.x, _3.y, 0.0, 1.0);
    v1 = _5;
    v2 = _7;
    v3 = _9;
    v4 = _11;
    v5 = _13;
    v6 = _15;
    v7 = _17;
    v8 = int(_19);
    gl_Position.y = -gl_Position.y;
}

