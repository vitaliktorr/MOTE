/* Original test-only Linux ELF. No libc, Android linker, network or installer.
 * Exercises actual PRoot path/syscall translation and PTY, not a shell mock. */
typedef unsigned long size_t;
#if defined(__aarch64__)
static long call(long n,long a,long b,long c) {
    register long x8 __asm__("x8")=n;
    register long x0 __asm__("x0")=a;
    register long x1 __asm__("x1")=b;
    register long x2 __asm__("x2")=c;
    __asm__ volatile("svc #0":"+r"(x0):"r"(x8),"r"(x1),"r"(x2):"memory","cc");
    return x0;
}
#define READ 63
#define WRITE 64
#define OPENAT 56
#define IOCTL 29
#define EXIT 93
#define CLONE 220
#define SETSID 157
#define GETPID 172
#define NANOSLEEP 101
#define EXECVE 221
#else
static long call(long n,long a,long b,long c) {
    long result;
    __asm__ volatile("syscall":"=a"(result):"a"(n),"D"(a),"S"(b),"d"(c):"rcx","r11","memory","cc");
    return result;
}
#define READ 0
#define WRITE 1
#define OPENAT 257
#define IOCTL 16
#define EXIT 60
#define CLONE 56
#define SETSID 112
#define GETPID 39
#define NANOSLEEP 35
#define EXECVE 59
#endif
static void print(const char *s){size_t n=0;while(s[n])n++;call(WRITE,1,(long)s,n);}
static void pid_line(long pid){
    char reverse[32],line[48]="CHILD_PID:";int n=0,length=10;
    do{reverse[n++]=(char)('0'+pid%10);pid/=10;}while(pid);
    while(n)line[length++]=reverse[--n];line[length++]=';';line[length++]='\n';
    call(WRITE,1,(long)line,length);
}
static int matches(const char *path,const char *value){
    char buf[64];long fd=call(OPENAT,-100,(long)path,0);
    if(fd<0)return 0;long n=call(READ,fd,(long)buf,sizeof(buf));
    long i=0;while(value[i]){if(i>=n||buf[i]!=value[i])return 0;i++;}return i==n;
}
static int equal(const char *a,const char *b){while(*a&&*a==*b){a++;b++;}return *a==*b;}
/* Preserve the initial Linux stack explicitly: no libc startup is involved. */
#if defined(__aarch64__)
__asm__(".global _start\n_start:\nmov x0, sp\nbl probe_main\n");
#else
__asm__(".global _start\n_start:\nmov %rsp, %rdi\nand $-16, %rsp\ncall probe_main\n");
#endif
__attribute__((noreturn,used)) void probe_main(long *stack){
    long argc=*stack;char **argv=(char **)(stack+1),**env=argv+argc+1;
#ifdef ENV_WRAPPER
    /* Test-only subset of env -i NAME=value ... /absolute/program args.
     * A real distribution supplies coreutils env; this is never shipped. */
    if(argc<4||!equal(argv[1],"-i"))call(EXIT,120,0,0);
    char *clean[32];long n=0,i=2;
    for(;i<argc&&argv[i][0]!='/';i++){
        if(n>=31)call(EXIT,121,0,0);
        clean[n++]=argv[i];
    }
    clean[n]=0;
    if(i<argc)call(EXECVE,(long)argv[i],(long)&argv[i],(long)clean);
    print("FAIL_EXECVE\n");call(EXIT,127,0,0);
#else
    if(argc!=3||!equal(argv[1],"argument with spaces")||!equal(argv[2],"Привет аргумент")){
        print("FAIL_ARGV\n");call(EXIT,8,0,0);
    }
    int count=0,tmp=0,home=0,path=0,term=0,lang=0,shell=0,user=0,logname=0;
    for(char **e=env;*e;e++){
        count++;tmp+=equal(*e,"TMPDIR=/tmp");home+=equal(*e,"HOME=/root");
        path+=equal(*e,"PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        term+=equal(*e,"TERM=xterm-256color");lang+=equal(*e,"LANG=C.UTF-8");
        shell+=equal(*e,"SHELL=/bin/sh");user+=equal(*e,"USER=root");logname+=equal(*e,"LOGNAME=root");
    }
    if(count!=8||tmp!=1||home!=1||path!=1||term!=1||lang!=1||shell!=1||user!=1||logname!=1){
        print("FAIL_ENV\n");call(EXIT,9,0,0);
    }
    if(!matches("/tmp/guest-marker","GUEST_TMP")){print("FAIL_TMP\n");call(EXIT,10,0,0);}
    print("GUEST_ENV_OK\n");
    if(!matches("/etc/mote-probe","GUEST_ROOT")){print("FAIL_ROOT\n");call(EXIT,1,0,0);}
    if(!matches("/projects/input.txt","PROJECT_BIND")){print("FAIL_BIND\n");call(EXIT,2,0,0);}
    if(!matches("input.txt","PROJECT_BIND")){print("FAIL_CWD\n");call(EXIT,3,0,0);}
    unsigned short ws[4]={0};
    if(call(IOCTL,0,0x5413,(long)ws)<0||ws[0]!=24||ws[1]!=80){print("FAIL_TTY\n");call(EXIT,4,0,0);}
    long child=call(CLONE,17,0,0);
    if(child<0){print("FAIL_CLONE\n");call(EXIT,6,0,0);}
    if(child==0){
        if(call(SETSID,0,0,0)<0){print("FAIL_SETSID\n");call(EXIT,7,0,0);}
        pid_line(call(GETPID,0,0,0));
        long delay[2]={60,0};for(;;)call(NANOSLEEP,(long)delay,0,0);
    }
    print("LINUX_ELF_READY\n");
    char buf[128];long n=call(READ,0,(long)buf,sizeof(buf));
    if(n>0){print("INPUT:");call(WRITE,1,(long)buf,n);}
    if(call(IOCTL,0,0x5413,(long)ws)<0||ws[0]!=30||ws[1]!=100){print("FAIL_RESIZE\n");call(EXIT,5,0,0);}
    print("LINUX_ELF_DONE\n");call(EXIT,23,0,0);
#endif
    for(;;){}
}
