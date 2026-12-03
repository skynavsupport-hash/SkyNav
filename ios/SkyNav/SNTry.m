#import "SNTry.h"

@implementation SNTry
+ (nullable NSString *)run:(void (NS_NOESCAPE ^)(void))block {
    @try { block(); return nil; }
    @catch (NSException *e) { return e.reason ?: e.name; }
}
@end
